package fi.oph.ovara.backend.yos

import fi.oph.ovara.backend.domain.{
  Fi,
  KKPaatettavaOpiskeluoikeusEntity,
  KKSitovastiVastaanottanut,
  KkPaatettavaOpiskeluoikeus,
  YosHenkilo,
  YosValintarekisteriTiedot
}
import fi.oph.ovara.backend.raportointi.dto.{
  buildKkPaatettavatOpiskeluoikeudetParamsForExcel,
  KkPaatettavatOpiskeluoikeudetParams
}
import fi.oph.ovara.backend.repository.{KkPaatettavatOpiskeluoikeudetRepository, ReadOnlyDatabase}
import fi.oph.ovara.backend.utils.{AuthoritiesUtil, CommonExcelParams, ExcelWriter}
import fi.oph.ovara.backend.yos.YosPredicate
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.slf4j.{Logger, LoggerFactory}
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.{Component, Service}

import java.time.{LocalDate, LocalDateTime}
import scala.util.{Failure, Success, Try}

@Service
class YosService(
  kkPaatettavatOpiskeluoikeudetRepository: KkPaatettavatOpiskeluoikeudetRepository,
  @Autowired db: ReadOnlyDatabase = null
) {

  val LOG: Logger = LoggerFactory.getLogger(classOf[YosService])

  def getPaattyvatOpiskeluOikeudet(
    orgOids: List[String],
    params: KkPaatettavatOpiskeluoikeudetParams
  ): List[KkPaatettavaOpiskeluoikeus] = {
    val opiskeluoikeudet         = getOpiskeluoikeudet(orgOids, params)
    val sitovastiVastaanottaneet = getSitovastivastaanottaneet(opiskeluoikeudet)
    val yossiinKuuluvatEhdokkaat: List[(KKPaatettavaOpiskeluoikeusEntity, List[KKSitovastiVastaanottanut])] =
      opiskeluoikeudet
        .map(o =>
          (
            o,
            sitovastiVastaanottaneet
              .filter(v =>
                v.oppijanumero.equals(o.oppijanumero)
                  && YosPredicate.onkoOikeusKoulutusAsteenMukaanYosinPiirissa(o, v)
              )
          )
        )
        .filter((_, vastaanotot) => vastaanotot.nonEmpty)
    val yossiinKuuluvatHenkilot =
      getYossinPiiriinKuuluvatHenkilot(yossiinKuuluvatEhdokkaat.map((o, vs) => (o, vs.head)), params)
    val yosValintarekisteriTiedot: Map[String, List[YosValintarekisteriTiedot]] = getYosValintarekisteriTiedot(
      yossiinKuuluvatHenkilot
    )
    // Jos henkilöllä on useampi sitova vastaanotto, valitaan se, jonka YOS-tiedot koskevat tätä opiskeluoikeutta,
    // tai jos sellaista ei ole, viimeisimpänä vastaanotettu
    val yossiinKuuluvat: List[(KKPaatettavaOpiskeluoikeusEntity, KKSitovastiVastaanottanut)] =
      yossiinKuuluvatEhdokkaat.map((o, vastaanotot) => {
        val yosTiedot   = yosValintarekisteriTiedot.getOrElse(o.oppijanumero, List.empty)
        val vastaanotto = vastaanotot
          .find(v =>
            yosTiedot
              .exists(t => t.hakemusOid.equals(v.hakemusOid) && t.naytettyPaatettavaOikeus.equals(o.yksiloivaTunniste))
          )
          .getOrElse(vastaanotot.maxBy(_.vastaanottoAjankohta.map(_.toEpochDay).getOrElse(Long.MinValue)))
        (o, vastaanotto)
      })
    yossiinKuuluvat
      .map((o, v) =>
        yossiinKuuluvatHenkilot
          .find(h => h.oppijanumero.equals(o.oppijanumero))
          .flatMap(h => {
            val matchingValintaRekisteriTieto = yosValintarekisteriTiedot
              .getOrElse(h.oppijanumero, List.empty)
              .find(tiedot =>
                tiedot.hakemusOid.equals(v.hakemusOid) && tiedot.naytettyPaatettavaOikeus
                  .equals(o.yksiloivaTunniste)
              )
            // Aloituspäivä päätellään aina uudelleen samoin kuin valintatulospalvelussa, jotta korjattu data
            // (esim. hakukohteen alkamisajankohta) näkyy raportilla.
            val uudenOpiskeluoikeudenAlkamispvm =
              YosService.paatteleAloituspvm(
                v.paateltyAlkamisajankohta,
                v.paateltyHenkilokohtainenSuunnitelma,
                v.vastaanottoAjankohta
              )
            // ei näytetä vastaanotettua uutta opiskeluoikeutta päätettävissä.
            // opikeluoikeuden alkupäivän vertailu vastaanottoajankohtaan on ainoa keino tunnistaa tilanne toistaiseksi
            val onJuuriVastaanotettuOpiskeluoikeus = (o.opiskeluoikeudenAlkuPvm, v.vastaanottoAjankohta) match {
              case (Some(alkuPvm), Some(vastaanottoAjankohta)) => !alkuPvm.isBefore(vastaanottoAjankohta)
              case _                                           => false
            }
            val opiskeluoikeudenPaattymispvm = uudenOpiskeluoikeudenAlkamispvm.map(_.minusDays(1))
            if (
              onJuuriVastaanotettuOpiskeluoikeus || !vastaaTilaHakuehtoa(
                o,
                opiskeluoikeudenPaattymispvm,
                params.opiskeluoikeudenTila
              )
            ) {
              None
            } else {
              Some(
                KkPaatettavaOpiskeluoikeus(
                  oppijanumero = v.oppijanumero,
                  hetu = h.hetu,
                  syntymaAika = h.syntymaAika.orNull,
                  sukunimi = h.sukunimi,
                  etunimet = h.etunimet,
                  kutsumanimi = h.kutsumanimi,
                  opiskelijaAvain = o.opiskelijaAvain,
                  opiskeluoikeusAvain = o.opiskeluoikeusAvain,
                  opiskeluoikeudenNimi = o.opiskeluoikeudenNimi,
                  opiskeluoikeudenPaattymispvm = opiskeluoikeudenPaattymispvm,
                  opiskeluoikeudenViimeisinTila = o.opiskeluoikeudenViimeisinTila,
                  naytettyHakijalle = matchingValintaRekisteriTieto
                    .exists(tieto => tieto.naytettyPaatettavaOikeus.equals(o.yksiloivaTunniste)),
                  hakemusOid = v.hakemusOid,
                  hakuOid = v.hakuOid,
                  hakuNimi = v.haunNimi,
                  hakukohdeOid = v.hakukohdeOid,
                  hakukohdeNimi = v.hakukohdeNimi,
                  oppilaitosOid = v.oppilaitosOid,
                  oppilaitosNimi = v.oppilaitosNimi,
                  vastaanottoAjankohta = v.vastaanottoAjankohta.get,
                  koulutusluokitusKoodit = v.koulutusKoodit,
                  uudenOpiskeluoikeudenAlkamispvm = uudenOpiskeluoikeudenAlkamispvm
                )
              )
            }
          })
      )
      .filter(_.isDefined)
      .map(_.get)
  }

  /**
   * Opiskeluoikeus on päätetty YOSin takia, kun VIRTAn loppupäivä on sama kuin YOSin mukainen päättymispäivä,
   * vaikka VIRTA-tila ei vielä olisikaan päätetty (päättymispäivä tulevaisuudessa).
   */
  private def onPaatettyYosinTakia(
    o: KKPaatettavaOpiskeluoikeusEntity,
    opiskeluoikeudenPaattymispvm: Option[LocalDate]
  ): Boolean =
    o.opiskeluoikeudenLoppuPvm.isDefined && o.opiskeluoikeudenLoppuPvm == opiskeluoikeudenPaattymispvm

  private def vastaaTilaHakuehtoa(
    o: KKPaatettavaOpiskeluoikeusEntity,
    opiskeluoikeudenPaattymispvm: Option[LocalDate],
    opiskeluoikeudenTila: Option[String]
  ): Boolean =
    opiskeluoikeudenTila.filterNot(_.isBlank) match {
      case Some("paatettavissa") => !onPaatettyYosinTakia(o, opiskeluoikeudenPaattymispvm)
      case Some("paatetty")      =>
        o.opiskeluoikeudenViimeisinTila == "7" || onPaatettyYosinTakia(o, opiskeluoikeudenPaattymispvm)
      case _ => true
    }

  private def getOpiskeluoikeudet(
    orgOids: List[String],
    params: KkPaatettavatOpiskeluoikeudetParams
  ): List[KKPaatettavaOpiskeluoikeusEntity] = {
    val opiskeluoikeudet = db
      .run(
        kkPaatettavatOpiskeluoikeudetRepository
          .opiskeluoikeudetQuery(orgOids, params.oppijanumero, params.opiskeluoikeudenTila),
        "opiskeluoikeudetQuery"
      )
      .filter(o => o.koulutusaste.isDefined)
      .toList
    LOG.info(s"Löytyi ${opiskeluoikeudet.size} kpl opiskeluoikeutta parametreilla $params")
    opiskeluoikeudet
  }

  private def getSitovastivastaanottaneet(
    opiskeluoikeudet: List[KKPaatettavaOpiskeluoikeusEntity]
  ): List[KKSitovastiVastaanottanut] = {
    val henkiloOids              = opiskeluoikeudet.map(o => o.oppijanumero).distinct
    val sitovastiVastaanottaneet =
      if (henkiloOids.isEmpty) List.empty
      else
        db
          .run(
            kkPaatettavatOpiskeluoikeudetRepository.vastaanottaneetQuery(henkiloOids),
            "sitovastiVastaanottaneetQuery"
          )
          .filter(v => v.koulutusasteet.nonEmpty)
          .toList
    LOG.info(
      s"Löytyi ${sitovastiVastaanottaneet.size} sitovaa vastaanottoa opiskeluoikeuksien henkilo oideille ${henkiloOids.size} kpl"
    )
    sitovastiVastaanottaneet
  }

  private def getYossinPiiriinKuuluvatHenkilot(
    yossiinKuuluvat: List[(KKPaatettavaOpiskeluoikeusEntity, KKSitovastiVastaanottanut)],
    params: KkPaatettavatOpiskeluoikeudetParams
  ): List[YosHenkilo] = {
    val yossiinKuuluvatHenkiloOidit = yossiinKuuluvat.map((o, _) => o.oppijanumero).distinct
    val yossiinKuuluvatHenkilot     =
      if (yossiinKuuluvatHenkiloOidit.isEmpty) List.empty
      else
        db
          .run(
            kkPaatettavatOpiskeluoikeudetRepository.henkilotQuery(yossiinKuuluvatHenkiloOidit, params),
            "yosHenkilotQuery"
          )
          .toList
    LOG.info(
      s"Löytyi ${yossiinKuuluvatHenkiloOidit.size} kpl henkiloa, joille löytyi ${yossiinKuuluvatHenkilot.size} kpl henkilöä parametreilla $params"
    )
    yossiinKuuluvatHenkilot
  }

  private def getYosValintarekisteriTiedot(
    yosHenkilot: List[YosHenkilo]
  ): Map[String, List[YosValintarekisteriTiedot]] = {
    if (yosHenkilot.isEmpty) {
      Map.empty
    } else {
      db
        .run(
          kkPaatettavatOpiskeluoikeudetRepository.valintarekisteriYosQuery(yosHenkilot.map(_.oppijanumero)),
          "valintarekisteriYosQuery"
        )
        .toList
        .groupBy(_.henkiloOid)
    }
  }
}

object YosService {

  /**
   * Vastaa valinta-tulos-servicen TimeUtils.getPaateltyAloitusajankohta -päättelyä:
   *  - henkilökohtainen suunnitelma: aloituspäivä on vastaanottopäivä
   *  - koulutuksen päätelty alkamispäivä mennyt vastaanotettaessa (esim. varasijalta hyväksytty): vastaanottopäivä
   *  - muuten koulutuksen päätelty alkamispäivä
   */
  def paatteleAloituspvm(
    hakukohteenAlkamispvm: Option[LocalDate],
    henkilokohtainenSuunnitelma: Boolean,
    vastaanottoAjankohta: Option[LocalDate]
  ): Option[LocalDate] =
    if (henkilokohtainenSuunnitelma) vastaanottoAjankohta
    else
      hakukohteenAlkamispvm.map(alkamispvm => vastaanottoAjankohta.filter(_.isAfter(alkamispvm)).getOrElse(alkamispvm))
}
