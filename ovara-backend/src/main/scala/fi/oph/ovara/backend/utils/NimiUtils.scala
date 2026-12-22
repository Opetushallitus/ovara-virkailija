package fi.oph.ovara.backend.utils

import java.util.Locale

object NimiUtils {

  /**
   * Kutsumanimi siistitään: jokaisen välilyönnillä tai yhdysmerkillä erotetun osan alkukirjain isoksi, muut
   * pieniksi (esim. "ANNA-LIISA" -> "Anna-Liisa"). Ylimääräiset välilyönnit poistetaan. Heittomerkki ei aloita
   * uutta osaa ("d'angelo" -> "D'angelo").
   */
  def normalisoiNimi(nimi: String): String =
    nimi.trim
      .split("\\s+")
      .filter(_.nonEmpty)
      .map(sana => sana.split("-", -1).map(isoAlkukirjain).mkString("-"))
      .mkString(" ")

  private def isoAlkukirjain(osa: String): String =
    if (osa.isEmpty) osa
    else {
      val ensimmainen = osa.codePointAt(0)
      val pituus      = Character.charCount(ensimmainen)
      new String(Character.toChars(Character.toTitleCase(ensimmainen))) +
        osa.substring(pituus).toLowerCase(Locale.ROOT)
    }
}
