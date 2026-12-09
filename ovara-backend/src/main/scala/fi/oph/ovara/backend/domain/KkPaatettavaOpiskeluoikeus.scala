package fi.oph.ovara.backend.domain

import java.time.LocalDate

case class KoulutusKoodi(
  koodiArvo: String,
  koodiUri: String
)

case class KkPaatettavaOpiskeluoikeus(
  sukunimi: String,
  etunimet: String,
  kutsumanimi: String,
  hetu: Option[String],
  syntymaAika: LocalDate,
  oppijanumero: String,
  opiskeluoikeudenNimi: Kielistetty,
  opiskeluoikeudenPaattymispvm: Option[LocalDate],
  opiskeluoikeudenViimeisinTila: String,
  opiskelijaAvain: String,
  opiskeluoikeusAvain: String,
  naytettyHakijalle: Boolean,
  hakemusOid: String,
  hakukohdeNimi: Kielistetty,
  hakukohdeOid: String,
  oppilaitosNimi: Kielistetty,
  oppilaitosOid: String,
  uudenOpiskeluoikeudenAlkamispvm: Option[LocalDate],
  vastaanottoAjankohta: LocalDate,
  hakuNimi: Kielistetty,
  hakuOid: String,
  koulutusluokitusKoodit: List[KoulutusKoodi]
)

case class KKPaatettavaOpiskeluoikeusEntity(
  opiskelijaAvain: String,
  opiskeluoikeusAvain: String,
  opiskeluoikeudenNimi: Kielistetty,
  opiskeluoikeudenAlkuPvm: Option[LocalDate],
  opiskeluoikeudenLoppuPvm: Option[LocalDate],
  opiskeluoikeudenViimeisinTila: String,
  koulutusaste: Option[String],
  koulutusKoodi: Option[String],
  linkitettyKoulutusAste: Option[String],
  linkitetynKoulutuksenTila: Option[String],
  myontaja: String,
  oppijanumero: String
) {
  def yksiloivaTunniste = s"${this.myontaja}_${this.opiskeluoikeusAvain}"
}

case class KKSitovastiVastaanottanut(
  oppijanumero: String,
  hakemusOid: String,
  hakukohdeOid: String,
  hakukohdeNimi: Kielistetty,
  vastaanottoAjankohta: Option[LocalDate],
  hakuOid: String,
  koulutusasteet: List[String],
  haunNimi: Kielistetty,
  oppilaitosOid: String,
  oppilaitosNimi: Kielistetty,
  koulutusKoodit: List[KoulutusKoodi],
  paateltyAlkamisajankohta: Option[LocalDate] = None,
  paateltyHenkilokohtainenSuunnitelma: Boolean = false
)

case class YosHenkilo(
  sukunimi: String,
  etunimet: String,
  kutsumanimi: String,
  hetu: Option[String],
  syntymaAika: Option[LocalDate],
  oppijanumero: String
)

case class YosValintarekisteriTiedot(
  henkiloOid: String,
  hakukohdeOid: String,
  hakemusOid: String,
  paateltyAloitusPvm: Option[LocalDate],
  /**
   * naytettyPaatettavaOikeus on tunniste, jota käytetään muissa palveluissa.
   * Tunniste koostuu opiskeluoikeuden myöntäjästä ja virta tunnisteesta.
   * Tunniste on muotoa $myontaja_$virtatunniste
   */
  naytettyPaatettavaOikeus: String
)
