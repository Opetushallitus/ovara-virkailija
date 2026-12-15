package fi.oph.ovara.backend.external.kkhakijat

import fi.oph.ovara.backend.service.CommonService
import fi.oph.ovara.backend.utils.Constants.HELSINKI_TIMEZONE
import org.slf4j.{Logger, LoggerFactory}
import org.springframework.stereotype.Service

import java.time.{OffsetDateTime, ZonedDateTime}
import java.time.format.DateTimeFormatter
import scala.collection.mutable
import scala.util.Try

@Service
class ExternalKKHakijatService(repository: ExternalKKHakijatRepository, commonService: CommonService) {
  val LOG: Logger = LoggerFactory.getLogger(classOf[ExternalKKHakijatService])

  // Suoritusrekisterin tapaan Suomen aikaa ilman aikavyöhykettä, kannan session aikavyöhykkeestä riippumatta.
  private val AikaleimaFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

  private def formatAikaleima(aikaleima: OffsetDateTime): String =
    aikaleima.atZoneSameInstant(HELSINKI_TIMEZONE).format(AikaleimaFormatter)

  def getKKHakijat(
    hakuOid: Option[String],
    hakukohdeOid: Option[String],
    organisaatioOid: Option[String],
    valintarajaus: Valintarajaus,
    scope: KayttooikeusScopeKK,
    hakukohderyhmaOid: Option[String] = None,
    oppijanumero: Option[String] = None
  ): Either[String, Seq[KKHakija]] = {
    Try {
      // Sekä rajapinnan organisaatioOid (rajaava parametri) että käyttäjän organisaatio-oikeudet
      // vertaillaan hakukohteen jarjestyspaikka_oidia vasten, joka on tyypillisesti toimipiste.
      // Molemmat on siis laajennettava lapsiorganisaatioihin, jotta koulutustoimija- tai
      // oppilaitostason valinta ja oikeus osuvat alempana oleviin järjestyspaikkoihin. Suren tapaan
      // laajennus sisältää myös passiiviset organisaatiot (ks. getOrganisaatioidenJaLastenOidit).
      // Hakukohderyhmäoikeudet eivät kulje tätä kautta, vaan ne laajennetaan hakukohde-oideiksi.
      val organisaatioOids =
        organisaatioOid.map(oid => commonService.getOrganisaatioidenJaLastenOidit(List(oid))).getOrElse(Nil)

      // Ryhmäoikeudet huomioidaan vain kun pyynnössä ei ole organisaatioOid-rajainta:
      // organisaatiorajaus on katettava käyttäjän organisaatio-oikeuksilla.
      // saaKaikkiTiedot ja isPaakayttaja: täyden oikeuden käyttäjän kohdalla omien
      // ryhmäoikeuksien laajentaminen olisi turhaa työtä, koska rivitason allowedMatch
      // päästää rivit läpi joka tapauksessa.
      val huomioiRyhmaoikeudet = !scope.saaKaikkiTiedot && organisaatioOid.isEmpty
      val kayttooikeusryhmat   = if (huomioiRyhmaoikeudet) scope.allowedHakukohderyhmaOids else Set.empty[String]

      // Sama hakukohderyhmä voi esiintyä sekä rajaimena että käyttöoikeutena, joten laajennus
      // haetaan kannasta kertaalleen per (ryhmä, haku).
      val ryhmanHakukohteetHaussa                                 = mutable.Map.empty[(String, String), Set[String]]
      def laajennaRyhma(ryhma: String, haku: String): Set[String] =
        ryhmanHakukohteetHaussa.getOrElseUpdate(
          (ryhma, haku),
          commonService.getHakukohderyhmanHakukohdeOids(ryhma, haku).toSet
        )
      def kayttooikeusryhmienHakukohteet(haut: Seq[String]): Set[String] =
        for { ryhma <- kayttooikeusryhmat; haku <- haut.toSet; hakukohde <- laajennaRyhma(ryhma, haku) } yield hakukohde

      val allowedOrgOids =
        if (scope.saaKaikkiTiedot) Set.empty[String]
        else commonService.getOrganisaatioidenJaLastenOidit(scope.allowedOrgOids.toList).toSet

      // Validointi estää hakukohderyhmaOid-rajaimen ilman hakuOidia.
      val rajaaHakukohteilla = hakukohdeOid.isDefined || hakukohderyhmaOid.isDefined
      val hakukohdeRajaus    =
        resolveHakukohdeRajaus(
          hakukohdeOid,
          hakukohderyhmaOid.map(ryhma => hakuOid.fold(Set.empty)(laajennaRyhma(ryhma, _)))
        )

      // Käyttäjän oikeuksia ei yhdistetä hakukohdeRajaukseen eikä viedä kyselyyn: kyselyn
      // hakukohde- ja organisaatiolistat JA:taan keskenään (ks. hakuFilterSqlFragment) ja
      // rajaaHakukohteilla kertoo nimenomaan pyynnön rajaimista. Rivikohtainen oikeustarkistus
      // tehdään matchesFiltersissä.
      //
      // Jos rajaimia annettiin mutta leikkaus on tyhjä, yksikään hakukohde ei täsmää. Kyselyä ei
      // saa ajaa: tyhjä hakukohdelista jättäisi voimaan vain organisaatiorajauksen ja laajentaisi
      // tuloksen koko organisaatioon.
      // saaKaikkiTiedot ja isPaakayttaja: täyden oikeuden käyttäjällä ei välttämättä ole organisaatio-
      // eikä ryhmäoikeuksia, joten hän näyttäisi muuten oikeudettomalta ja saisi tyhjän tuloksen.
      // Ilman hakuOidia (oppijanumerohaku) ryhmäoikeuksien hakukohteet selviävät vasta kyselyn jälkeen.
      val ryhmaoikeuksiaPyynnonHakuun =
        hakuOid.fold(kayttooikeusryhmat.nonEmpty)(haku => kayttooikeusryhmienHakukohteet(Seq(haku)).nonEmpty)
      val eiOikeuksiaPyynnonRajaimiin =
        !scope.saaKaikkiTiedot && allowedOrgOids.isEmpty && !ryhmaoikeuksiaPyynnonHakuun
      val kkHakijaRows =
        if (eiOikeuksiaPyynnonRajaimiin) {
          LOG.info("Käyttäjän oikeudet eivät kata pyynnön rajaimia, palautetaan tyhjä tulos")
          Seq.empty
        } else if (rajaaHakukohteilla && hakukohdeRajaus.isEmpty) Seq.empty
        else
          repository.selectKKHakijat(hakuOid, hakukohdeRajaus.toSeq, organisaatioOids, valintarajaus, oppijanumero)

      // Ryhmäoikeudet laajennetaan niissä hauissa, joista hakijoita haetaan: pyydetyssä haussa, tai
      // oppijanumerohaussa ilman hakuOidia henkilön hakemusten hauissa. Rajattu käyttäjä saa
      // oppijanumerohaussa vain ne hakutoiveet, joihin hänellä on oikeus; muuten tyhjän tuloksen
      // kuten Suressa (ei 403:a).
      val haut                      = hakuOid.fold(kkHakijaRows.map(_.hakuOid).distinct)(Seq(_))
      val kayttooikeusHakukohdeOids = kayttooikeusryhmienHakukohteet(haut)
      if (kayttooikeusryhmat.nonEmpty) {
        LOG.debug(
          s"Käyttäjän ${kayttooikeusryhmat.size} hakukohderyhmäoikeutta laajeni " +
            s"${kayttooikeusHakukohdeOids.size} hakukohteeksi hauissa ${haut.mkString(", ")}"
        )
      }

      // copy eikä limited: limited rakentaisi uuden scopen ja pudottaisi ryhmäoikeudet pois.
      val expandedScope =
        if (scope.saaKaikkiTiedot) scope
        else
          scope.copy(
            allowedOrgOids = allowedOrgOids,
            allowedHakukohdeOidsFromHakukohderyhmat = kayttooikeusHakukohdeOids
          )

      if (kkHakijaRows.isEmpty) {
        Nil
      } else {
        val hakemusOids          = kkHakijaRows.map(_.hakemusOid).toSet
        val hakemusRows          = repository.selectHakemukset(hakemusOids)
        val ylioppilaatByHakemus =
          repository.selectYlioppilaat(hakemusOids).map(y => y.hakemusOid -> y).toMap
        val hakemuksetByOid = hakemusRows.groupBy(_.hakemusOid)
        // Kaudet, joilla hakijalla on vastaanotto yhden paikan säännön piirissä olevaan hakukohteeseen.
        val ypsVastaanottoKaudet: Map[String, Set[Alkamiskausi]] =
          repository
            .selectYpsVastaanotot(hakemusOids)
            .flatMap(v => v.yps.ypsKausi.map(v.hakemusOid -> _))
            .toSet
            .groupMap(_._1)(_._2)
        // Yksi hetki koko vastaukselle vastaanoton määräajan ja varasijasääntöjen vertailuun.
        val nyt = ZonedDateTime.now(HELSINKI_TIMEZONE)

        kkHakijaRows.flatMap { row =>
          val hakemuksenRivit = hakemuksetByOid.getOrElse(row.hakemusOid, Seq.empty)
          // Hakutoiveiden väliset säännöt lasketaan kaikista hakemuksen hakutoiveista ennen rajausta.
          val tilat = hakemuksenTilat(hakemuksenRivit, ypsVastaanottoKaudet.getOrElse(row.hakemusOid, Set.empty), nyt)
          val matchingRows = hakemuksenRivit
            .filter(r =>
              matchesFilters(r, tilat(r.hakukohdeOid), hakukohdeRajaus, organisaatioOids, valintarajaus, expandedScope)
            )
          if (matchingRows.isEmpty) None
          else {
            val hakemukset = matchingRows.map(mRow =>
              mRow.asKKHakemus(
                hakuOid = row.hakuOid,
                hakuVuosi = row.vuosi.getOrElse(0),
                hakuKausi = row.kausi.getOrElse(""),
                hakemusnumero = row.hakemusOid,
                hakemusJattoAikaleima = row.jatetty.map(formatAikaleima),
                hakemusViimeinenMuokkausAikaleima = row.muokattu.map(formatAikaleima),
                valinnanAikaleima = mRow.valinnanAikaleima.map(formatAikaleima),
                pohjakoulutus = row.pohjakoulutus,
                julkaisulupa = row.valintatuloksenJulkaisulupa,
                tila = tilat(mRow.hakukohdeOid)
              )
            )
            Some(row.asHakija(hakemukset, ylioppilaatByHakemus.get(row.hakemusOid)))
          }
        }
      }
    }.toEither.left
      .map { exception =>
        LOG.error("Error fetching kk hakijat", exception)
        "virhe.tietokanta"
      }
  }

  /**
   * Leikkaa hakukohde- ja hakukohderyhmäparametrit yhdeksi joukoksi hakukohde-oideja:
   * hakukohde JA hakukohderyhmä yhdessä tarkoittavat "tämä hakukohde, jos se kuuluu ryhmään".
   * Hakukohderyhmä on annettu valmiiksi laajennettuna sen hakukohde-oideiksi (ks. kutsuja).
   *
   * Tyhjä joukko tarkoittaa joko ettei rajaimia annettu tai ettei leikkaus osu mihinkään --
   * kutsuja erottaa nämä parametreista (ks. rajaaHakukohteilla).
   */
  private def resolveHakukohdeRajaus(
    hakukohdeOid: Option[String],
    rajaavanRyhmanHakukohteet: Option[Set[String]]
  ): Set[String] =
    List(hakukohdeOid.map(Set(_)), rajaavanRyhmanHakukohteet).flatten
      .reduceOption(_ intersect _)
      .getOrElse(Set.empty)

  private def matchesFilters(
    row: KKHakemusRow,
    tila: VtsTila,                 // Hakutoiveen lopullinen tila (hakemuksenTilat), sama kuin vastauksessa
    hakukohdeOids: Set[String],    // Hakukohde- ja hakukohderyhmäparametreista leikattu
    organisaatioOids: Seq[String], // Rajapinnan parametri lapsiorganisaatioineen
    valintarajaus: Valintarajaus,
    scope: KayttooikeusScopeKK // Käyttäjän oikeudet: organisaatiot lapsineen ja ryhmien hakukohteet
  ): Boolean = {
    // selectHakemukset hakee kaikki osumien hakemusten hakutoiveet, joten sama rajaus on
    // toistettava tässä -- muuten ryhmän ulkopuoliset hakutoiveet palaisivat mukaan. Tyhjä
    // rajausjoukko tarkoittaa tässä aina "ei rajausta": tyhjän leikkauksen tapaus on karsittu jo
    // kutsujassa. Huomaa että käyttöoikeusjoukoissa (allowedOrgOids, allowedHakukohdeOidsFromHakukohderyhmat)
    // tyhjyys tarkoittaa päinvastaista: ei oikeuksia, ei osumia.
    val hakukohdeMatch = hakukohdeOids.isEmpty || hakukohdeOids.contains(row.hakukohdeOid)
    val orgMatch       = organisaatioOids.isEmpty || row.jarjestyspaikkaOid.exists(organisaatioOids.contains)
    // Organisaatio-oikeus TAI hakukohderyhmäoikeus riittää.
    val allowedMatch = scope.saaKaikkiTiedot ||
      row.jarjestyspaikkaOid.exists(scope.allowedOrgOids.contains) ||
      scope.allowedHakukohdeOidsFromHakukohderyhmat.contains(row.hakukohdeOid)
    // Suren tapaan rajaus tehdään valinta-tulos-servicen tavalla lasketulla tilalla, jonka vastaus näyttää.
    // Kyselyn tilaehto on vain esirajaus (ks. ExternalKKHakijatRepository.stateSqlFragment).
    val stateMatch = valintarajaus match {
      case Valintarajaus.HAKENEET        => true
      case Valintarajaus.HYVAKSYTYT      => Valintatila.hyvaksytyt(tila.valinnanTila)
      case Valintarajaus.VASTAANOTTANEET => Vastaanottotila.vastaanottaneet(tila.vastaanottotila)
    }
    hakukohdeMatch && orgMatch && allowedMatch && stateMatch
  }
}
