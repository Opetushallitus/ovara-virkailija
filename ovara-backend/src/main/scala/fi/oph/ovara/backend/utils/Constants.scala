package fi.oph.ovara.backend.utils

import fi.oph.ovara.backend.domain.{En, Fi, Kieli, Sv}

import java.time.ZoneId
import java.time.format.{DateTimeFormatter, DateTimeFormatterBuilder}
import java.time.temporal.ChronoField
import java.util.Locale

object Constants {
  val HAKUTOIVEET_TITLES: List[String] =
    List(
      "toive1",
      "toive2",
      "toive3",
      "toive4",
      "toive5",
      "toive6",
      "toive7"
    )
  val KK_HAKUTOIVEET_TITLES: List[String] =
    List(
      "toive1",
      "toive2",
      "toive3",
      "toive4",
      "toive5",
      "toive6"
    )

  val HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES: List[String] =
    List(
      "hakijat-yht",
      "ensisijaisia",
      "varasija",
      "hyvaksytyt",
      "vastaanottaneet",
      "lasna",
      "poissa",
      "ilm-yht",
      "aloituspaikat"
    )

  val KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES: List[String] =
    List(
      "hakijat-yht",
      "ensisijaisia",
      "ensikertalaisia",
      "hyvaksytyt",
      "vastaanottaneet",
      "lasna",
      "poissa",
      "ilm-yht",
      "maksuvelvollisia"
    )

  val KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_ALOITUSPAIKAT_TITLES: List[String] =
    List(
      "valinnan-aloituspaikat",
      "aloituspaikat"
    )

  val OPH_PAAKAYTTAJA_OID          = "1.2.246.562.10.00000000001"
  val OPH_PAAKAYTTAJA_AUTHORITY    = s"ROLE_APP_OVARA-VIRKAILIJA_OPH_PAAKAYTTAJA_$OPH_PAAKAYTTAJA_OID"
  val HAKENEET_AUTHORITY_PREFIX    = "ROLE_APP_OVARA-VIRKAILIJA_HAKENEET_"
  val KK_HAKENEET_AUTHORITY_PREFIX = "ROLE_APP_OVARA-VIRKAILIJA_KK_HAKENEET_"

  // Oikeus kaikkiin KK-hakijarajapinnan tietoihin. Tarvitaan jotta oppijanumerohaku olisi mielekäs,
  // mutta sallii myös muiden parametrien käytön.
  val OILI_AUTHORITY_PREFIX = "ROLE_APP_OVARA-VIRKAILIJA_OILI"

  val KOULUTUSTOIMIJARAPORTTI = "koulutustoimijaraportti"
  val OPPILAITOSRAPORTTI      = "oppilaitosraportti"
  val TOIMIPISTERAPORTTI      = "toimipisteraportti"

  val KORKEAKOULURAPORTTI    = "korkeakoulu"
  val TOISEN_ASTEEN_RAPORTTI = "toinen aste"

  val POSTIOSOITEFIELDS: List[String] = List("lahiosoite", "postinumero", "postitoimipaikka")

  val ISO_LOCAL_DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
  val DATE_FORMATTER_FOR_EXCEL: DateTimeFormatter      = DateTimeFormatter.ofPattern("d.M.yyyy")
  val DATE_FORMATTER_FOR_JSON: DateTimeFormatter       = DateTimeFormatter.ofPattern("dd.MM.yyyy")

  val PSQL_TIMESTAMPTZ_FORMATTER: DateTimeFormatter = new DateTimeFormatterBuilder()
    .append(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
    .optionalStart()
    .appendFraction(ChronoField.NANO_OF_SECOND, 0, 6, true)
    .optionalEnd()
    .appendOffset("+HH:mm", "+00")
    .toFormatter()

  val HELSINKI_TIMEZONE: ZoneId                   = ZoneId.of("Europe/Helsinki")
  val DEFAULT_DATE_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d.M.yyyy 'klo' HH:mm").withZone(HELSINKI_TIMEZONE)
  val SWEDISH_DATE_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d.M.yyyy 'kl.' HH:mm").withZone(HELSINKI_TIMEZONE)
  val ENGLISH_DATE_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM. d, yyyy 'at' HH:mm a z").withLocale(Locale.US).withZone(HELSINKI_TIMEZONE)
  val LANGUAGE_FORMATTER_MAP: Map[String, DateTimeFormatter] =
    Map("fi" -> DEFAULT_DATE_TIME_FORMAT, "sv" -> SWEDISH_DATE_TIME_FORMAT, "en" -> ENGLISH_DATE_TIME_FORMAT)

  // Sarakkeen sisällön leveys merkkeinä, mitoitettu niin että suurin osa arvoista mahtuu näkyviin.
  // Lopullinen leveys on tämän ja otsikon pituudesta suurempi.
  val KK_HAKIJAT_SISALLON_LEVEYDET: Map[String, Int] = Map(
    "hakijanSukunimi"        -> 18,
    "hakijanEtunimi"         -> 22,
    "turvakielto"            -> 5,
    "hetu"                   -> 11,
    "syntymaAika"            -> 10,
    "kansalaisuudet"         -> 15,
    "oppijanumero"           -> 26,
    "hakemusOid"             -> 35,
    "toimipiste"             -> 50,
    "hakukohteenNimi"        -> 80,
    "hakukelpoisuus"         -> 16,
    "prioriteetti"           -> 3,
    "valintatieto"           -> 12,
    "ehdollisestiHyvaksytty" -> 5,
    "valintatiedonPvm"       -> 10,
    "vastaanottotieto"       -> 24,
    "viimVastaanottopaiva"   -> 10,
    "ensikertalainen"        -> 5,
    "ilmoittautuminen"       -> 20,
    "pohjakoulutus"          -> 12,
    "maksuvelvollisuus"      -> 14,
    "hakemusmaksunTila"      -> 12,
    "markkinointilupa"       -> 5,
    "sahkoinenViestintalupa" -> 5,
    "lahiosoite"             -> 25,
    "postinumero"            -> 5,
    "postitoimipaikka"       -> 15,
    "kotikunta"              -> 12,
    "asuinmaa"               -> 10,
    "puhelinnumero"          -> 14,
    "sahkoposti"             -> 35
  )
  // Valintatapajonon tilan leveys: riittää yleisimmille tiloille (esim. "Hylätty, Et ole ensikertalainen hakija.").
  // Sarake levennetään jonon nimen mittaiseksi, jos nimi on pidempi.
  val KK_HAKIJAT_VALINTATAPAJONON_SISALLON_LEVEYS = 40
  val KK_HAKIJAT_SARAKKEEN_LISATILA               = 2
  val EXCEL_MAX_SARAKELEVEYS                      = 255
}
