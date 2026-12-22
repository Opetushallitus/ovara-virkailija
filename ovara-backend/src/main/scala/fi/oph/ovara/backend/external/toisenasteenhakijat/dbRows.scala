package fi.oph.ovara.backend.external.toisenasteenhakijat

import fi.oph.ovara.backend.domain.Kielistetty
import fi.oph.ovara.backend.utils.NimiUtils
import org.json4s.jackson.JsonMethods
import org.json4s.JString
import org.json4s.jvalue2monadic
import org.slf4j.{Logger, LoggerFactory}

import java.time.OffsetDateTime
import scala.util.Try

private val LOG: Logger =
  LoggerFactory.getLogger("fi.oph.ovara.backend.external.toisenasteenhakijat.HarkinnanvaraisuudenSyy")

private val urheilijaLukioLinjaCodes: Set[String] =
  Set("lukiolinjaterityinenkoulutustehtava_0105", "lukiopainotukset_0105")

private val LinjaWithoutVersion = """([^#]+)(?:#.*)?""".r

private val valintaTilaMapping: Map[String, String] = Map(
  "HYVAKSYTTY"                     -> "1",
  "HARKINNANVARAISESTI_HYVAKSYTTY" -> "1",
  "VARASIJALTA_HYVAKSYTTY"         -> "1",
  "VARALLA"                        -> "2",
  "HYLATTY"                        -> "3",
  "PERUNUT"                        -> "4",
  "PERUUNTUNUT"                    -> "4",
  "PERUUTETTU"                     -> "5"
)

private val vastaanotonTilaMapping: Map[String, String] = Map(
  "VASTAANOTTANUT_SITOVASTI"      -> "3",
  "EHDOLLISESTI_VASTAANOTTANUT"   -> "3",
  "PERUNUT"                       -> "4",
  "EI_VASTAANOTETTU_MAARA_AIKANA" -> "5",
  "PERUUTETTU"                    -> "6"
)

private val ilmoittautumisenTilaMapping: Map[String, String] = Map(
  "EI_TEHTY"              -> "1",
  "LASNA_KOKO_LUKUVUOSI"  -> "2",
  "POISSA_KOKO_LUKUVUOSI" -> "3",
  "EI_ILMOITTAUTUNUT"     -> "4",
  "LASNA_SYKSY"           -> "5",
  "POISSA_SYKSY"          -> "6",
  "LASNA"                 -> "7",
  "POISSA"                -> "8"
)

private val harkinnanvaraisuudenSyyMapping: Map[String, String] = Map(
  "ATARU_OPPIMISVAIKEUDET"                   -> "1",
  "ATARU_SOSIAALISET_SYYT"                   -> "2",
  "ATARU_KOULUTODISTUSTEN_VERTAILUVAIKEUDET" -> "3",
  "ATARU_ULKOMAILLA_OPISKELTU"               -> "3",
  "SURE_EI_PAATTOTODISTUSTA"                 -> "4",
  "ATARU_EI_PAATTOTODISTUSTA"                -> "4",
  "ATARU_RIITTAMATON_TUTKINTOKIELEN_TAITO"   -> "5",
  "SURE_YKS_MAT_AI"                          -> "6",
  "ATARU_YKS_MAT_AI"                         -> "6",
  "EI_HARKINNANVARAINEN"                     -> "",
  "EI_HARKINNANVARAINEN_HAKUKOHDE"           -> ""
)

private val KausiPattern = """kausi_([sk])(?:#\d+)?""".r

private def normalizeKausi(opt: Option[String]): Option[String] =
  opt.collect { case KausiPattern(arvo) => arvo.toUpperCase }

/**
 * Pick the first (vuosi, kausi) tuple where BOTH values are non-null.
 *  Returns (None, None) if no tuple qualifies. Atomic per source table --
 *  callers pass one tuple per source in priority order.
 */
private def pickVuosiKausiAtomically(
  candidates: (Option[Int], Option[String])*
): (Option[Int], Option[String]) =
  candidates
    .find { case (v, k) => v.isDefined && k.isDefined }
    .getOrElse((None, None))

private def convertHarkinnanvaraisuudenSyy(syy: String): String =
  harkinnanvaraisuudenSyyMapping.getOrElse(
    syy, {
      LOG.warn(s"No mapping found for harkinnanvaraisuuden_syy: $syy")
      "999"
    }
  )

/**
 * Per-hakukohde info attached to the toinen aste yhteishaku hakemus row.
 *  Mirrors the JSON shape of `gen_hakemus_toinenaste_yhteishaku.hakukohteet[]`.
 */
case class HakemusHakukohde(
  oid: String,
  terveys: Option[Boolean],
  aiempiPeruminen: Option[Boolean],
  kiinnostunutKaksoistutkinnosta: Option[Boolean]
)

case class HakijaRow(
  oppijanumero: String,
  hakemusOid: String,
  sahkoposti: String,
  puhelin: String,
  lahiosoite: String,
  postinumero: String,
  postitoimipaikka: String,
  hakuOid: String,
  etunimet: Option[String],
  kutsumanimi: Option[String],
  sukunimi: Option[String],
  hetu: Option[String],
  asuinmaa: Option[String],
  kansalaisuudet: Seq[String],
  kotikunta: Option[String],
  sukupuoli: Option[Int],
  koulutusmarkkinointilupa: Option[Boolean],
  kiinnostunutOppisopimuksesta: Option[Boolean],
  sahkoinenviestintalupa: Option[Boolean],
  valintatuloksenJulkaisulupa: Option[Boolean],
  jatetty: Option[OffsetDateTime],
  muokattu: Option[OffsetDateTime],
  aidinkieli: Option[String],
  opetuskieli: Option[String],
  pohjakoulutus: Option[String],
  todistusvuosi: Option[String],
  lisapistekoulutus: Option[String],
  hakuVuosi: Option[Int],
  hakuKausi: Option[String]
) {

  /**
   * `hakukohdeVuosiKausi` ja `toteutusVuosiKausi` johdetaan hakemuksen KAIKISTA hakutoiveista
   *  (ks. ExternalToisenAsteenHakijatService), ei suodatetuista -- aiemmat SQL-alikyselyt näkivät
   *  koko hakutoivejoukon. Prioriteetti: hakukohde -> haku -> toteutus.
   */
  def asHakija(
    hakutoiveet: Seq[HakijaHakutoive],
    lahtokoulu: Option[LahtokouluRow],
    hakukohdeVuosiKausi: (Option[Int], Option[String]),
    toteutusVuosiKausi: (Option[Int], Option[String]),
    yhteishakuTiedot: Option[ToisenAsteenYhteishakuRow]
  ): ToisenAsteenHakija = {
    val (vuosi, rawKausi) = pickVuosiKausiAtomically(
      hakukohdeVuosiKausi,
      (hakuVuosi, hakuKausi),
      toteutusVuosiKausi
    )
    val kausi = normalizeKausi(rawKausi)

    ToisenAsteenHakija(
      oppijanumero = oppijanumero,
      sahkoposti = sahkoposti,
      matkapuhelin = puhelin,
      lahiosoite = lahiosoite,
      postinumero = postinumero,
      postitoimipaikka = postitoimipaikka,
      hetu = hetu,
      sukunimi = sukunimi,
      etunimet = etunimet,
      kutsumanimi = kutsumanimi.map(NimiUtils.normalisoiNimi),
      maa = asuinmaa,
      kansalaisuudet = kansalaisuudet,
      kotikunta = kotikunta,
      sukupuoli = sukupuoli.map(_.toString),
      aidinkieli = aidinkieli,
      opetuskieli = opetuskieli,
      koulutusmarkkinointilupa = koulutusmarkkinointilupa,
      kiinnostunutoppisopimuksesta = kiinnostunutOppisopimuksesta,
      sahkoisenAsioinninLupa = sahkoinenviestintalupa,
      huoltaja1 = yhteishakuTiedot.flatMap(_.huoltaja1),
      huoltaja2 = yhteishakuTiedot.flatMap(_.huoltaja2),
      hakemus = HakijaHakemus(
        hakemusnumero = hakemusOid,
        hakutoiveet = hakutoiveet,
        vuosi = vuosi.map(_.toString),
        kausi = kausi,
        hakemuksenJattopaiva = jatetty,
        hakemuksenMuokkauspaiva = muokattu,
        lahtokoulu = lahtokoulu.flatMap(_.oppilaitoskoodi),
        lahtokoulunnimi = lahtokoulu.flatMap(_.oppilaitosNimi),
        luokka = lahtokoulu.flatMap(_.luokka),
        luokkataso = lahtokoulu.flatMap(_.suoritusTyyppi).flatMap(LahtokouluRow.suoritusTyyppiToLuokkataso),
        pohjakoulutus = pohjakoulutus,
        todistusvuosi = todistusvuosi,
        lisapistekoulutus = lisapistekoulutus,
        julkaisulupa = valintatuloksenJulkaisulupa
      )
    )
  }
}

/** gen_hakemus_toinenaste_yhteishaku, haettuna omana kyselynään. Ks. repositoryn kommentti. */
case class ToisenAsteenYhteishakuRow(
  hakemusOid: String,
  huoltaja1: Option[Huoltaja],
  huoltaja2: Option[Huoltaja],
  hakukohteetTiedot: Map[String, HakemusHakukohde],
  kiinnostunutAmmatillinen: Option[Boolean],
  urheilijaKysymyksetLukio: Option[UrheilijanLisakysymykset],
  urheilijaKysymyksetAmm: Option[UrheilijanLisakysymykset]
)

case class LahtokouluRow(
  hakemusOid: String,
  oppilaitoskoodi: Option[String],
  oppilaitosNimi: Option[String],
  luokka: Option[String],
  suoritusTyyppi: Option[String]
)

object LahtokouluRow {
  private val passthroughSuoritusTyyppi: Set[String] = Set(
    "AIKUISTEN_PERUSOPETUS",
    "PERUSOPETUKSEEN_VALMISTAVA_OPETUS",
    "TELMA",
    "TUVA",
    "VAPAA_SIVISTYSTYO"
  )

  def suoritusTyyppiToLuokkataso(s: String): Option[String] = s match {
    case "VUOSILUOKKA_7"                   => Some("7")
    case "VUOSILUOKKA_8"                   => Some("8")
    case "VUOSILUOKKA_9"                   => Some("9")
    case v if passthroughSuoritusTyyppi(v) => Some(v)
    case _                                 => None
  }
}

case class HakijaHakutoiveRow(
  hakemusOid: String,
  hakukohdeOid: String,
  hakutoivenumero: Int,
  jarjestyspaikkaOid: Option[String],
  oppilaitos: Option[String],
  opetuspisteennimi: Kielistetty,
  hakukohteenLinjaJson: Option[String],
  jarjestaaUrheilijanAmmkoulutusta: Option[Boolean],
  koulutusKoodiurit: Seq[String],
  valintatieto: Option[String],
  vastaanottotieto: Option[String],
  ilmoittautumisenTila: Option[String],
  harkinnanvaraisuudenSyy: Option[String],
  pisteet: Option[BigDecimal],
  keskiarvoValintalaskennasta: Option[String],
  // Hakemustason vuosi/kausi-ehdokkaat. *Present kertoo onko hakukohde-/toteutusrivi olemassa;
  // arvot voivat olla NULL vaikka rivi on. Ks. HakijaRow.asHakija.
  hakukohdePresent: Boolean,
  hakukohdeVuosi: Option[Int],
  hakukohdeKausi: Option[String],
  toteutusPresent: Boolean,
  toteutusVuosi: Option[Int],
  toteutusKausi: Option[String]
) {
  def asHakutoive(
    koodistot: Map[String, KoodistoArvo],
    urheilijanLisakysymyksetLukio: Option[UrheilijanLisakysymykset],
    urheilijanLisakysymyksetAmm: Option[UrheilijanLisakysymykset],
    kiinnostunutAmmatillinen: Option[Boolean],
    hakukohteetTiedot: Map[String, HakemusHakukohde]
  ): HakijaHakutoive = {
    val linja            = parseLinja(hakukohteenLinjaJson)
    val isUrheilijaLukio = linja.exists(urheilijaLukioLinjaCodes.contains)
    val isAmmUrheilija   = jarjestaaUrheilijanAmmkoulutusta.contains(true) && kiinnostunutAmmatillinen.getOrElse(false)

    // Prioriteettijärjestys: jos kyseessä urheilijalukio, käytetään lomakkeelta lukiopuolen kysymyksiä. Jos ei lukio, käytetään ammatillisia jos relevanttia.
    val urheilijanLisakysymykset =
      if (isUrheilijaLukio) urheilijanLisakysymyksetLukio
      else if (isAmmUrheilija) urheilijanLisakysymyksetAmm
      else None

    val hakukohdeTiedot = hakukohteetTiedot.get(hakukohdeOid)

    HakijaHakutoive(
      hakukohdeOid = hakukohdeOid,
      hakujno = hakutoivenumero,
      oppilaitos = oppilaitos,
      opetuspiste = jarjestyspaikkaOid,
      opetuspisteennimi = Option(opetuspisteennimi).filter(_.nonEmpty),
      koulutus = koulutusKoodiurit.headOption.flatMap(koodistot.get),
      urheilijanammatillinenkoulutus =
        jarjestaaUrheilijanAmmkoulutusta.map(_ && kiinnostunutAmmatillinen.getOrElse(false)),
      urheilijanLisakysymykset = urheilijanLisakysymykset,
      terveys = hakukohdeTiedot.flatMap(_.terveys),
      aiempiperuminen = hakukohdeTiedot.flatMap(_.aiempiPeruminen),
      kaksoistutkinto = hakukohdeTiedot.flatMap(_.kiinnostunutKaksoistutkinnosta),
      valinta = valintatieto.flatMap(valintaTilaMapping.get),
      vastaanotto = vastaanottotieto.map(vastaanotonTilaMapping.get).getOrElse(Some("1")),
      lasnaolo = ilmoittautumisenTila.flatMap(ilmoittautumisenTilaMapping.get),
      harkinnanvaraisuusperuste = harkinnanvaraisuudenSyy.map(convertHarkinnanvaraisuudenSyy).filter(_.nonEmpty),
      yhteispisteet = pisteet,
      keskiarvo = keskiarvoValintalaskennasta
    )
  }

  /**
   * Extract the `linja` koodi from the hakukohteen_linja jsonb and drop any
   *  `#<version>` suffix so it can be compared against an unversioned koodi set.
   */
  private def parseLinja(jsonOpt: Option[String]): Option[String] =
    jsonOpt
      .flatMap(json => Try(JsonMethods.parse(json) \ "linja").toOption)
      .collect { case JString(LinjaWithoutVersion(base)) => base }
}
