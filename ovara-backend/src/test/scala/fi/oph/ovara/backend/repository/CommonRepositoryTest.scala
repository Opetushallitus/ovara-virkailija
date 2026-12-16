package fi.oph.ovara.backend.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.{BeforeEach, Test}
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import slick.jdbc.PostgresProfile.api.*

/**
 * selectHakukohderyhmat ajetaan oikeaa kantaa vasten, jotta testi kertoo mitä ryhmiä käyttäjä
 * tosiasiassa saa. Oikeudet tulevat metodin parametreina, joten niiden vaihteluun
 * ei tarvita käyttäjä- tai authority-koneistoa.
 *
 * Huom: tämä ei kata oikeuslistojen johtamista käyttäjän authorityistä.
 */
@SpringBootTest
@ActiveProfiles(Array("test"))
class CommonRepositoryTest {

  @Autowired
  private val db: ReadOnlyDatabase = null

  @Autowired
  private val commonRepository: CommonRepository = null

  private val HAKU_OID       = "1.2.246.562.29.00000000000000021303"
  private val TOINEN_HAKU    = "1.2.246.562.29.00000000000000021304"
  private val RYHMA_A        = "1.2.246.562.28.00000000000000000001"
  private val RYHMA_B        = "1.2.246.562.28.00000000000000000002"
  private val RYHMA_TOISESSA = "1.2.246.562.28.00000000000000000003"
  private val ORG_A          = "1.2.246.562.10.00000000000000000486"
  private val ORG_B          = "1.2.246.562.10.00000000000000000487"

  @BeforeEach
  def initSchema(): Unit = {
    db.run(sqlu"""DROP SCHEMA IF EXISTS gen, pub CASCADE""", "Drop everything")
    db.run(
      sqlu"""
          CREATE SCHEMA pub;

          CREATE TABLE pub.pub_dim_hakukohderyhma (
              hakukohderyhma_oid  text NOT NULL PRIMARY KEY,
              hakukohderyhma_nimi text
          );

          CREATE TABLE pub.pub_dim_hakukohderyhma_ja_hakukohteet (
              hakukohderyhma_oid text NOT NULL,
              hakukohde_oid      text NOT NULL,
              haku_oid           text
          );

          CREATE TABLE pub.pub_dim_hakukohde (
              hakukohde_oid       text NOT NULL PRIMARY KEY,
              tila                text,
              jarjestyspaikka_oid text
          );

          CREATE TABLE pub.pub_dim_organisaatio_rakenne (
              parent_oid text,
              child_oid  text
          );
          """,
      "Create pub schema"
    )

    // RyhmäA:n hakukohde on orgA:ssa, ryhmäB:n orgB:ssä -- eri järjestyspaikat, jotta
    // organisaatio-oikeus erottelee ne. RYHMA_TOISESSA on eri haussa.
    insertRyhma(RYHMA_A, "hk-a", ORG_A, HAKU_OID)
    insertRyhma(RYHMA_B, "hk-b", ORG_B, HAKU_OID)
    insertRyhma(RYHMA_TOISESSA, "hk-c", ORG_A, TOINEN_HAKU)
  }

  private def insertRyhma(ryhmaOid: String, hakukohdeOid: String, jarjestyspaikka: String, hakuOid: String): Unit = {
    db.run(
      sqlu"""INSERT INTO pub.pub_dim_hakukohderyhma VALUES ($ryhmaOid, '{"fi":"Ryhmä"}')""",
      "Insert hakukohderyhma"
    )
    db.run(
      sqlu"""INSERT INTO pub.pub_dim_hakukohde VALUES ($hakukohdeOid, 'julkaistu', $jarjestyspaikka)""",
      "Insert hakukohde"
    )
    db.run(
      sqlu"""INSERT INTO pub.pub_dim_hakukohderyhma_ja_hakukohteet VALUES ($ryhmaOid, $hakukohdeOid, $hakuOid)""",
      "Insert hakukohderyhma_ja_hakukohteet"
    )
  }

  private def hakukohderyhmaOids(
    kayttooikeusOrgOids: List[String],
    kayttooikeusHakukohderyhmaOids: List[String],
    isOphPaakayttaja: Boolean,
    haut: List[String] = List(HAKU_OID)
  ): Set[String] =
    db.run(
      commonRepository.selectHakukohderyhmat(
        kayttooikeusOrgOids,
        kayttooikeusHakukohderyhmaOids,
        haut,
        isOphPaakayttaja
      ),
      "selectHakukohderyhmat"
    ).map(_.hakukohderyhma_oid)
      .toSet

  @Test
  def paakayttajaSeesEveryHakukohderyhma(): Unit =
    assertEquals(
      Set(RYHMA_A, RYHMA_B),
      hakukohderyhmaOids(List.empty, List.empty, isOphPaakayttaja = true)
    )

  @Test
  def organisaatioOikeusLimitsToRyhmatOfOwnJarjestyspaikka(): Unit =
    assertEquals(
      Set(RYHMA_A),
      hakukohderyhmaOids(List(ORG_A), List.empty, isOphPaakayttaja = false)
    )

  @Test
  def hakukohderyhmaOikeusLimitsToThatRyhma(): Unit =
    assertEquals(
      Set(RYHMA_B),
      hakukohderyhmaOids(List.empty, List(RYHMA_B), isOphPaakayttaja = false)
    )

  // Oikeuslajit yhdistetään OR:lla, ei AND:lla.
  @Test
  def organisaatioAndHakukohderyhmaOikeudetAreUnioned(): Unit =
    assertEquals(
      Set(RYHMA_A, RYHMA_B),
      hakukohderyhmaOids(List(ORG_A), List(RYHMA_B), isOphPaakayttaja = false)
    )

  // Regressiovahti: ilman rajausta kysely palauttaisi kaikki ryhmät.
  @Test
  def userWithoutAnyOikeudetSeesNoRyhmat(): Unit =
    assertEquals(
      Set.empty,
      hakukohderyhmaOids(List.empty, List.empty, isOphPaakayttaja = false)
    )

  @Test
  def hautParameterLimitsToRyhmatInGivenHaku(): Unit =
    assertEquals(
      Set(RYHMA_TOISESSA),
      hakukohderyhmaOids(List.empty, List.empty, isOphPaakayttaja = true, haut = List(TOINEN_HAKU))
    )

  // ---- Hakukohderyhmien laajennus hakukohteiksi (external-rajapinnat) ----

  private def ryhmienHakukohteet(ryhmat: Set[String], haut: Set[String]): Set[(String, String)] =
    db.run(
      commonRepository.selectHakukohderyhmienHakukohdeOids(ryhmat, haut),
      "selectHakukohderyhmienHakukohdeOids"
    ).toSet

  @Test
  def ryhmienHakukohteetAreReturnedPerRyhma(): Unit =
    assertEquals(
      Set(RYHMA_A -> "hk-a", RYHMA_B -> "hk-b"),
      ryhmienHakukohteet(Set(RYHMA_A, RYHMA_B), Set(HAKU_OID))
    )

  // Ryhmän jäsenyys on hakukohtaista: muiden hakujen hakukohteet eivät tule mukaan.
  @Test
  def ryhmienHakukohteetAreLimitedToGivenHaut(): Unit = {
    assertEquals(
      Set(RYHMA_A -> "hk-a"),
      ryhmienHakukohteet(Set(RYHMA_A, RYHMA_TOISESSA), Set(HAKU_OID))
    )
    assertEquals(
      Set(RYHMA_A -> "hk-a", RYHMA_TOISESSA -> "hk-c"),
      ryhmienHakukohteet(Set(RYHMA_A, RYHMA_TOISESSA), Set(HAKU_OID, TOINEN_HAKU))
    )
  }

  // ---- Organisaatioiden jälkeläiset (external-rajapinnat) ----

  private val KOULUTUSTOIMIJA = "1.2.246.562.10.00000000000000000501"
  private val OPPILAITOS      = "1.2.246.562.10.00000000000000000502"
  private val TOIMIPISTE      = "1.2.246.562.10.00000000000000000503"
  private val OPPILAITOS_2    = "1.2.246.562.10.00000000000000000504"
  private val TOIMIPISTE_2    = "1.2.246.562.10.00000000000000000505"

  /**
   * Koulutustoimija -> oppilaitos -> toimipiste ja sen rinnalla oppilaitos 2 -> toimipiste 2 kuten
   *  int_organisaatio_rakenne sen rakentaa: transitiivisesti ja rivi myös jokaiselle organisaatiolle itselleen.
   *  Rakenteessa ei ole tilaa, joten passiiviset organisaatiot ovat mukana kuten muutkin.
   */
  private def insertOrganisaatioRakenne(): Unit =
    Seq(
      KOULUTUSTOIMIJA -> KOULUTUSTOIMIJA,
      KOULUTUSTOIMIJA -> OPPILAITOS,
      KOULUTUSTOIMIJA -> TOIMIPISTE,
      KOULUTUSTOIMIJA -> OPPILAITOS_2,
      KOULUTUSTOIMIJA -> TOIMIPISTE_2,
      OPPILAITOS      -> OPPILAITOS,
      OPPILAITOS      -> TOIMIPISTE,
      TOIMIPISTE      -> TOIMIPISTE,
      OPPILAITOS_2    -> OPPILAITOS_2,
      OPPILAITOS_2    -> TOIMIPISTE_2,
      TOIMIPISTE_2    -> TOIMIPISTE_2
    ).foreach { case (parent, child) =>
      db.run(
        sqlu"""INSERT INTO pub.pub_dim_organisaatio_rakenne VALUES ($parent, $child)""",
        "Insert organisaatio_rakenne"
      )
    }

  private def jalkelaiset(oids: String*): Set[String] =
    db.run(
      commonRepository.selectOrganisaatioidenJaJalkelaistenOidit(oids.toList),
      "selectOrganisaatioidenJaJalkelaistenOidit"
    ).toSet

  @Test
  def jalkelaisetIncludeTheOrganisaatioAndEveryLevelBelowIt(): Unit = {
    insertOrganisaatioRakenne()
    assertEquals(
      Set(KOULUTUSTOIMIJA, OPPILAITOS, TOIMIPISTE, OPPILAITOS_2, TOIMIPISTE_2),
      jalkelaiset(KOULUTUSTOIMIJA)
    )
    assertEquals(Set(OPPILAITOS, TOIMIPISTE), jalkelaiset(OPPILAITOS))
    assertEquals(Set(TOIMIPISTE), jalkelaiset(TOIMIPISTE))
  }

  // Oppilaitoksen jälkeläisissä ei ole saman koulutustoimijan toisen oppilaitoksen toimipistettä.
  @Test
  def jalkelaisetDoNotIncludeASiblingBranch(): Unit = {
    insertOrganisaatioRakenne()
    assertEquals(Set(OPPILAITOS, TOIMIPISTE), jalkelaiset(OPPILAITOS))
    assertEquals(Set(OPPILAITOS_2, TOIMIPISTE_2), jalkelaiset(OPPILAITOS_2))
  }

  @Test
  def jalkelaisetOfSeveralOrganisaatiotAreUnionedWithoutDuplicates(): Unit = {
    insertOrganisaatioRakenne()
    assertEquals(Set(OPPILAITOS, TOIMIPISTE), jalkelaiset(OPPILAITOS, TOIMIPISTE))
  }

  @Test
  def jalkelaisetOfUnknownOrganisaatioAreEmpty(): Unit = {
    insertOrganisaatioRakenne()
    assertEquals(Set.empty, jalkelaiset("1.2.246.562.10.00000000000000000999"))
  }
}
