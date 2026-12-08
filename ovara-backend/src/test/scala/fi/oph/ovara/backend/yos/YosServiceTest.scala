package fi.oph.ovara.backend.yos

import fi.oph.ovara.backend.raportointi.dto.KkPaatettavatOpiskeluoikeudetParams
import fi.oph.ovara.backend.repository.{KkPaatettavatOpiskeluoikeudetRepository, ReadOnlyDatabase}
import fi.oph.ovara.backend.yos.YosTestUtils.{HENKILO, OPISKELUOIKEUS, ORG_OID, VASTAANOTTO, YOS_VALINTAREKISTERI}
import org.junit.jupiter.api.Assertions.{assertEquals, assertFalse, assertNull, assertTrue}
import org.junit.jupiter.api.TestInstance.Lifecycle
import org.junit.jupiter.api.{Test, TestInstance}
import org.mockito.ArgumentMatchers.any
import org.mockito.{ArgumentMatchers, Mockito}
import org.mockito.Mockito.when

import java.time.LocalDate

@Test
@TestInstance(Lifecycle.PER_CLASS)
class YosServiceTest {

  private val db = Mockito.mock(classOf[ReadOnlyDatabase])

  private val repository = KkPaatettavatOpiskeluoikeudetRepository()

  private val service: YosService = YosService(repository, db)

  private val params = KkPaatettavatOpiskeluoikeudetParams(oppilaitos = ORG_OID)

  private val orgs = List(ORG_OID)

  @Test
  def eiPalautaMitaanJosPaatettaviaOikeuksiaEiLoydy(): Unit = {
    when(db.run(any(), any())).thenReturn(List.empty)
    assertTrue(service.getPaattyvatOpiskeluOikeudet(orgs, params).isEmpty)
  }

  @Test
  def eiPalautaMitaanJosSitovastiVastaanottaneitaEiLoydy(): Unit = {
    when(db.run(any(), ArgumentMatchers.eq("opiskeluoikeudetQuery"))).thenReturn(List(OPISKELUOIKEUS))
    when(db.run(any(), ArgumentMatchers.eq("sitovastiVastaanottaneetQuery"))).thenReturn(List.empty)
    assertTrue(service.getPaattyvatOpiskeluOikeudet(orgs, params).isEmpty)
  }

  @Test
  def palauttaaPaattyvatOpiskeluoikeudet(): Unit = {
    when(db.run(any(), ArgumentMatchers.eq("opiskeluoikeudetQuery"))).thenReturn(List(OPISKELUOIKEUS))
    when(db.run(any(), ArgumentMatchers.eq("sitovastiVastaanottaneetQuery"))).thenReturn(List(VASTAANOTTO))
    when(db.run(any(), ArgumentMatchers.eq("yosHenkilotQuery"))).thenReturn(List(HENKILO))
    when(db.run(any(), ArgumentMatchers.eq("valintarekisteriYosQuery"))).thenReturn(List(YOS_VALINTAREKISTERI))
    val oikeudet = service.getPaattyvatOpiskeluOikeudet(orgs, params)
    assertEquals(1, oikeudet.size)
    val oikeus = oikeudet.head
    assertEquals("Ruhtinas", oikeus.etunimet)
    assertEquals("Nukettaja", oikeus.sukunimi)
    assertEquals("Ruhtinas", oikeus.kutsumanimi)
    assertEquals(None, oikeus.hetu)
    assertEquals(HENKILO.syntymaAika.get, oikeus.syntymaAika)
    assertEquals(VASTAANOTTO.haunNimi, oikeus.hakuNimi)
    assertEquals(VASTAANOTTO.hakemusOid, oikeus.hakemusOid)
    assertEquals(VASTAANOTTO.vastaanottoAjankohta.get, oikeus.vastaanottoAjankohta)
    assertEquals(VASTAANOTTO.oppijanumero, oikeus.oppijanumero)
    assertEquals(VASTAANOTTO.hakukohdeOid, oikeus.hakukohdeOid)
    assertEquals(VASTAANOTTO.hakuOid, oikeus.hakuOid)
    assertEquals(VASTAANOTTO.hakukohdeNimi, oikeus.hakukohdeNimi)
    assertEquals(VASTAANOTTO.oppilaitosOid, oikeus.oppilaitosOid)
    assertEquals(VASTAANOTTO.oppilaitosNimi, oikeus.oppilaitosNimi)
    assertEquals(OPISKELUOIKEUS.opiskeluoikeudenNimi, oikeus.opiskeluoikeudenNimi)
    assertEquals(OPISKELUOIKEUS.opiskeluoikeudenViimeisinTila, oikeus.opiskeluoikeudenViimeisinTila)
    assertEquals(OPISKELUOIKEUS.opiskeluoikeusAvain, oikeus.opiskeluoikeusAvain)
    assertTrue(oikeus.naytettyHakijalle)
    assertEquals(Some(LocalDate.of(2026, 7, 15)), oikeus.uudenOpiskeluoikeudenAlkamispvm)
    assertEquals(Some(LocalDate.of(2026, 7, 14)), oikeus.opiskeluoikeudenPaattymispvm)
  }

  @Test
  def palauttaaPaattyvatOpiskeluoikeudetIlmanValintarekisterinYosTietojakin(): Unit = {
    when(db.run(any(), ArgumentMatchers.eq("opiskeluoikeudetQuery"))).thenReturn(List(OPISKELUOIKEUS))
    when(db.run(any(), ArgumentMatchers.eq("sitovastiVastaanottaneetQuery"))).thenReturn(List(VASTAANOTTO))
    when(db.run(any(), ArgumentMatchers.eq("yosHenkilotQuery"))).thenReturn(List(HENKILO))
    when(db.run(any(), ArgumentMatchers.eq("valintarekisteriYosQuery"))).thenReturn(List.empty)
    val oikeudet = service.getPaattyvatOpiskeluOikeudet(orgs, params)
    assertEquals(1, oikeudet.size)
    val oikeus = oikeudet.head
    assertEquals("Ruhtinas", oikeus.etunimet)
    assertEquals("Nukettaja", oikeus.sukunimi)
    assertEquals("Ruhtinas", oikeus.kutsumanimi)
    assertEquals(None, oikeus.hetu)
    assertEquals(HENKILO.syntymaAika.get, oikeus.syntymaAika)
    assertEquals(VASTAANOTTO.haunNimi, oikeus.hakuNimi)
    assertEquals(VASTAANOTTO.hakemusOid, oikeus.hakemusOid)
    assertEquals(VASTAANOTTO.vastaanottoAjankohta.get, oikeus.vastaanottoAjankohta)
    assertEquals(VASTAANOTTO.oppijanumero, oikeus.oppijanumero)
    assertEquals(VASTAANOTTO.hakukohdeOid, oikeus.hakukohdeOid)
    assertEquals(VASTAANOTTO.hakuOid, oikeus.hakuOid)
    assertEquals(VASTAANOTTO.hakukohdeNimi, oikeus.hakukohdeNimi)
    assertEquals(VASTAANOTTO.oppilaitosOid, oikeus.oppilaitosOid)
    assertEquals(VASTAANOTTO.oppilaitosNimi, oikeus.oppilaitosNimi)
    assertEquals(OPISKELUOIKEUS.opiskeluoikeudenNimi, oikeus.opiskeluoikeudenNimi)
    assertEquals(OPISKELUOIKEUS.opiskeluoikeudenViimeisinTila, oikeus.opiskeluoikeudenViimeisinTila)
    assertEquals(OPISKELUOIKEUS.opiskeluoikeusAvain, oikeus.opiskeluoikeusAvain)
    assertFalse(oikeus.naytettyHakijalle)
    assertEquals(None, oikeus.uudenOpiskeluoikeudenAlkamispvm)
    assertEquals(None, oikeus.opiskeluoikeudenPaattymispvm)
  }

  @Test
  def yhdistaaOpiskeluoikeudenJaVastaanotonOppijanumerollaVaikkaOpiskelijaAvainOnLinkitettyOid(): Unit = {
    val linkitettyOid = "1.2.246.562.24.00000000001"
    when(db.run(any(), ArgumentMatchers.eq("opiskeluoikeudetQuery")))
      .thenReturn(List(OPISKELUOIKEUS.copy(opiskelijaAvain = linkitettyOid)))
    when(db.run(any(), ArgumentMatchers.eq("sitovastiVastaanottaneetQuery"))).thenReturn(List(VASTAANOTTO))
    when(db.run(any(), ArgumentMatchers.eq("yosHenkilotQuery")))
      .thenReturn(List(HENKILO.copy(hetu = Some("010100A9999"))))
    when(db.run(any(), ArgumentMatchers.eq("valintarekisteriYosQuery"))).thenReturn(List(YOS_VALINTAREKISTERI))
    val oikeudet = service.getPaattyvatOpiskeluOikeudet(orgs, params)
    assertEquals(1, oikeudet.size)
    val oikeus = oikeudet.head
    assertEquals(Some("010100A9999"), oikeus.hetu)
    assertEquals(linkitettyOid, oikeus.opiskelijaAvain)
    assertEquals(VASTAANOTTO.oppijanumero, oikeus.oppijanumero)
    assertTrue(oikeus.naytettyHakijalle)
  }

  @Test
  def eiPalautaVastaanotettuaOpiskeluoikeuttaPaattyvana(): Unit = {
    when(db.run(any(), ArgumentMatchers.eq("opiskeluoikeudetQuery"))).thenReturn(
      List(OPISKELUOIKEUS.copy(opiskeluoikeudenAlkuPvm = Some(VASTAANOTTO.vastaanottoAjankohta.get.plusDays(1))))
    )
    when(db.run(any(), ArgumentMatchers.eq("sitovastiVastaanottaneetQuery"))).thenReturn(List(VASTAANOTTO))
    when(db.run(any(), ArgumentMatchers.eq("yosHenkilotQuery"))).thenReturn(List(HENKILO))
    when(db.run(any(), ArgumentMatchers.eq("valintarekisteriYosQuery")))
      .thenReturn(List(YOS_VALINTAREKISTERI.copy(paateltyAloitusPvm = VASTAANOTTO.vastaanottoAjankohta)))
    val oikeudet = service.getPaattyvatOpiskeluOikeudet(orgs, params)
    assertTrue(oikeudet.isEmpty)
  }

  private val YOSIN_PAATTYMISPVM = LocalDate.of(2026, 7, 14)

  private def haeTilalla(
    tila: Option[String],
    opiskeluoikeus: fi.oph.ovara.backend.domain.KKPaatettavaOpiskeluoikeusEntity
  ) = {
    when(db.run(any(), ArgumentMatchers.eq("opiskeluoikeudetQuery"))).thenReturn(List(opiskeluoikeus))
    when(db.run(any(), ArgumentMatchers.eq("sitovastiVastaanottaneetQuery"))).thenReturn(List(VASTAANOTTO))
    when(db.run(any(), ArgumentMatchers.eq("yosHenkilotQuery"))).thenReturn(List(HENKILO))
    when(db.run(any(), ArgumentMatchers.eq("valintarekisteriYosQuery"))).thenReturn(List(YOS_VALINTAREKISTERI))
    service.getPaattyvatOpiskeluOikeudet(orgs, params.copy(opiskeluoikeudenTila = tila))
  }

  private val yosinTakiaPaatetty = OPISKELUOIKEUS.copy(opiskeluoikeudenLoppuPvm = Some(YOSIN_PAATTYMISPVM))
  private val muuLoppuPvm        = OPISKELUOIKEUS.copy(opiskeluoikeudenLoppuPvm = Some(YOSIN_PAATTYMISPVM.plusDays(1)))

  @Test
  def yosinTakiaPaatettyNakyyPaatettyHaussa(): Unit =
    assertEquals(1, haeTilalla(Some("paatetty"), yosinTakiaPaatetty).size)

  @Test
  def yosinTakiaPaatettyEiNayPaatettavissaHaussa(): Unit =
    assertTrue(haeTilalla(Some("paatettavissa"), yosinTakiaPaatetty).isEmpty)

  @Test
  def yosinTakiaPaatettyNakyyKaikkiHaussa(): Unit =
    assertEquals(1, haeTilalla(None, yosinTakiaPaatetty).size)

  @Test
  def eriLoppuPvmEiNayPaatettyHaussaMuttaNakyyPaatettavissa(): Unit = {
    assertTrue(haeTilalla(Some("paatetty"), muuLoppuPvm).isEmpty)
    assertEquals(1, haeTilalla(Some("paatettavissa"), muuLoppuPvm).size)
  }

  @Test
  def ilmanLoppuPvmaaNakyyPaatettavissaMuttaEiPaatetty(): Unit = {
    assertEquals(1, haeTilalla(Some("paatettavissa"), OPISKELUOIKEUS).size)
    assertTrue(haeTilalla(Some("paatetty"), OPISKELUOIKEUS).isEmpty)
  }

  @Test
  def virrassaPaatettyNakyyPaatettyHaussa(): Unit =
    assertEquals(1, haeTilalla(Some("paatetty"), OPISKELUOIKEUS.copy(opiskeluoikeudenViimeisinTila = "7")).size)

}
