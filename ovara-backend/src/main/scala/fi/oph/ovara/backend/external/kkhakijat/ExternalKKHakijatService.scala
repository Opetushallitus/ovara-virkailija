package fi.oph.ovara.backend.external.kkhakijat

import fi.oph.ovara.backend.service.CommonService
import fi.oph.ovara.backend.utils.Constants.HELSINKI_TIMEZONE
import org.slf4j.{Logger, LoggerFactory}
import org.springframework.stereotype.Service

import java.time.{OffsetDateTime, ZonedDateTime}
import java.time.format.DateTimeFormatter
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

      // Ryhmät laajennetaan hakukohteiksi haun sisällä. Kun haku on annettu, rajaava ryhmä ja
      // käyttäjän oikeusryhmät laajennetaan samalla kyselyllä jo tässä, koska rajaava ryhmä tarvitaan
      // hakijakyselyyn. Validointi estää hakukohderyhmaOid-rajaimen ilman hakuOidia.
      val ryhmatPyydetyssaHaussa    = ryhmienHakukohteet(hakukohderyhmaOid.toSet ++ kayttooikeusryhmat, hakuOid.toSet)
      val rajaaHakukohteilla        = hakukohdeOid.isDefined || hakukohderyhmaOid.isDefined
      val rajaavanRyhmanHakukohteet = hakukohderyhmaOid.map(ryhmatPyydetyssaHaussa.getOrElse(_, Set.empty))
      val hakukohdeRajaus           = resolveHakukohdeRajaus(hakukohdeOid, rajaavanRyhmanHakukohteet)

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
      val eiOikeuksiaPyynnonRajaimiin =
        !scope.saaKaikkiTiedot && scope.allowedOrgOids.isEmpty && kayttooikeusryhmat.isEmpty
      val kkHakijaRows =
        if (eiOikeuksiaPyynnonRajaimiin) {
          LOG.info("Käyttäjän oikeudet eivät kata pyynnön rajaimia, palautetaan tyhjä tulos")
          Seq.empty
        } else if (rajaaHakukohteilla && hakukohdeRajaus.isEmpty) Seq.empty
        else
          repository.selectKKHakijat(hakuOid, hakukohdeRajaus.toSeq, organisaatioOids, valintarajaus, oppijanumero)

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
        // Oppijanumerohaussa ilman hakuOidia oikeusryhmät laajennetaan henkilön hakemusten hauissa.
        val kayttooikeusryhmienHakukohteet =
          if (hakuOid.isDefined) ryhmatPyydetyssaHaussa
          else ryhmienHakukohteet(kayttooikeusryhmat, kkHakijaRows.map(_.hakuOid).toSet)
        val kayttooikeudet =
          laajennaKayttooikeudet(
            scope,
            kayttooikeusryhmat.flatMap(kayttooikeusryhmienHakukohteet.getOrElse(_, Set.empty))
          )

        val hakijatJaHakutoiveet = kkHakijaRows.flatMap { row =>
          val hakemuksenRivit = hakemuksetByOid.getOrElse(row.hakemusOid, Seq.empty)
          // Hakutoiveiden väliset säännöt lasketaan kaikista hakemuksen hakutoiveista ennen rajausta.
          val tilat = hakemuksenTilat(hakemuksenRivit, ypsVastaanottoKaudet.getOrElse(row.hakemusOid, Set.empty), nyt)
          val matchingRows = hakemuksenRivit
            .filter(r =>
              matchesFilters(r, tilat(r.hakukohdeOid), hakukohdeRajaus, organisaatioOids, valintarajaus, kayttooikeudet)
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
            Some(row -> hakemukset)
          }
        }

        // Suren tapaan koulusivistyskielet vain hakijoille, jotka ovat ottaneet jonkin palautetun
        // hakutoiveen paikan vastaan sitovasti; muille tyhjä lista.
        val sitovastiVastaanottaneet = hakijatJaHakutoiveet.collect {
          case (row, hakemukset)
              if hakemukset.exists(_.vastaanottotieto.contains(Vastaanottotila.VASTAANOTTANUT_SITOVASTI)) =>
            row.hakemusOid
        }.toSet
        val koulusivistyskieletByHakemus =
          repository
            .selectKoulusivistyskielet(sitovastiVastaanottaneet)
            .map(k => k.hakemusOid -> k.koulusivistyskielet)
            .toMap

        hakijatJaHakutoiveet.map { case (row, hakemukset) =>
          row.asHakija(
            hakemukset,
            ylioppilaatByHakemus.get(row.hakemusOid),
            koulusivistyskieletByHakemus.getOrElse(row.hakemusOid, Nil)
          )
        }
      }
    }.toEither.left
      .map { exception =>
        LOG.error("Error fetching kk hakijat", exception)
        "virhe.tietokanta"
      }
  }

  // Ilman ryhmiä tai hakuja ei kysellä lainkaan: täyden oikeuden käyttäjältä ja organisaatioOid-
  // rajatusta pyynnöstä ryhmäoikeudet on jo pudotettu pois.
  private def ryhmienHakukohteet(ryhmat: Set[String], haut: Set[String]): Map[String, Set[String]] =
    if (ryhmat.isEmpty || haut.isEmpty) Map.empty
    else commonService.getHakukohderyhmienHakukohdeOids(ryhmat, haut)

  /**
   * Käyttäjän oikeudet rivitason tarkistukseen (matchesFilters): organisaatio-oikeudet
   * lapsiorganisaatioineen ja ryhmäoikeuksien hakukohteet.
   */
  private def laajennaKayttooikeudet(
    scope: KayttooikeusScopeKK,
    ryhmaoikeuksienHakukohteet: Set[String]
  ): KayttooikeusScopeKK =
    if (scope.saaKaikkiTiedot) scope
    else {
      if (scope.allowedHakukohderyhmaOids.nonEmpty) {
        LOG.debug(s"Käyttäjän hakukohderyhmäoikeudet laajenivat ${ryhmaoikeuksienHakukohteet.size} hakukohteeksi")
      }
      // copy eikä limited: limited rakentaisi uuden scopen ja pudottaisi ryhmäoikeudet pois.
      scope.copy(
        allowedOrgOids = commonService.getOrganisaatioidenJaLastenOidit(scope.allowedOrgOids.toList).toSet,
        allowedHakukohdeOidsFromHakukohderyhmat = ryhmaoikeuksienHakukohteet
      )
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
