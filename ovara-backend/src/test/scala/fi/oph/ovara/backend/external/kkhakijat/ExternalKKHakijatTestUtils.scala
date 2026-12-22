package fi.oph.ovara.backend.external.kkhakijat

import fi.oph.ovara.backend.external.kkhakijat.ExternalKKHakijatTestData.*
import fi.oph.ovara.backend.repository.ReadOnlyDatabase
import slick.jdbc.PostgresProfile.api.*

import java.time.format.DateTimeFormatter

trait ExternalKKHakijatTestUtils {
  private val SECONDS_TZ_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")

  val db: ReadOnlyDatabase

  /** Minimal fixture: init schema + a hakija with default hakemus/hakukohde/hakutoive. */
  def seedMinimalHakija(): Unit = {
    initSchema()
    insertHakemus()
    insertHakukohde()
    insertHakutoive()
  }

  def insertHenkilo(
    oppijanumero: String = OPPIJANUMERO,
    aidinkieli: Option[String] = Some(AIDINKIELI_RAW),
    syntymaaika: Option[java.time.LocalDate] = None,
    kaikkiKansalaisuudet: Option[String] = Some(KANSALAISUUS_JSON),
    kansalaisuus: Option[String] = Some(SUOMI_KOODI),
    turvakielto: Option[Boolean] = Some(false),
    hetu: Option[String] = Some(HETU),
    etunimet: Option[String] = Some(ETUNIMET),
    sukunimi: Option[String] = Some(SUKUNIMI),
    sukupuoli: Option[Int] = Some(SUKUPUOLI)
  ): Unit = {
    val syntymaaikaStr = syntymaaika.map(_.toString)
    db.run(
      sqlu"""INSERT INTO gen.gen_henkilo VALUES (
          $oppijanumero, $oppijanumero, $aidinkieli, $syntymaaikaStr::date,
          $kaikkiKansalaisuudet::jsonb, $kansalaisuus, $turvakielto,
          $hetu, $etunimet, $sukunimi, $sukupuoli
        )""",
      "Insert test kk-henkilö"
    )
  }

  /**
   * Insert an additional gen_henkilo row that links `henkiloOid` to the master `oppijanumero`.
   *  The master row itself is inserted separately (insertHenkilo), or left out to test a missing master.
   */
  def insertHenkiloAlias(
    oppijanumero: String,
    henkiloOid: String,
    aidinkieli: Option[String] = None,
    syntymaaika: Option[java.time.LocalDate] = None,
    kaikkiKansalaisuudet: Option[String] = None,
    turvakielto: Option[Boolean] = None,
    hetu: Option[String] = None,
    etunimet: Option[String] = None,
    sukunimi: Option[String] = None,
    sukupuoli: Option[Int] = None
  ): Unit = {
    val syntymaaikaStr = syntymaaika.map(_.toString)
    db.run(
      sqlu"""INSERT INTO gen.gen_henkilo VALUES (
          $oppijanumero, $henkiloOid, $aidinkieli, $syntymaaikaStr::date,
          $kaikkiKansalaisuudet::jsonb, NULL, $turvakielto,
          $hetu, $etunimet, $sukunimi, $sukupuoli
        )""",
      "Insert test kk-henkilö alias"
    )
  }

  def insertSupaTieto(
    hakemusOid: String = HAKEMUS_OID,
    avain: String,
    arvo: Option[String]
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_supa_tieto VALUES($hakemusOid, $avain, $arvo)""",
      "Insert test kk-supa_tieto"
    )
  }

  def insertYlioppilas(
    henkiloOid: String = OPPIJANUMERO,
    onYlioppilas: Boolean = true,
    valmistumisVuosi: Option[Int] = None
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_ylioppilas VALUES ($henkiloOid, $onYlioppilas, $valmistumisVuosi)""",
      "Insert test kk-ylioppilas"
    )
  }

  /** Supan perusopetuksen suoritus; `kielet = None` on SQL NULL kuten muilla kuin oppimäärillä. */
  def insertSupaSuoritusKoski(
    henkiloOid: String = OPPIJANUMERO,
    kielet: Option[Seq[String]] = Some(Seq("FI")),
    tyyppi: String = "PerusopetuksenOppimaara",
    tila: String = "VALMIS",
    lahdejarjestelma: String = "KOSKI"
  ): Unit = {
    val metadata   = s"""{"lahdejarjestelma":"$lahdejarjestelma"}"""
    val kieletJson =
      kielet.map(_.map(k => s"""{"arvo":"$k","koodisto":"kieli","versio":null}""").mkString("[", ",", "]"))
    db.run(
      sqlu"""INSERT INTO gen.gen_supa_suoritus_koski VALUES (
          $henkiloOid, $metadata::jsonb, $tila, $tyyppi, $kieletJson::jsonb
        )""",
      "Insert test kk-supa_suoritus_koski"
    )
  }

  def insertHaku(
    hakuOid: String = HAKU_OID,
    kohdejoukkoKoodiuri: String = "haunkohdejoukko_12#1",
    koulutuksenAlkamisvuosi: Option[Int] = None,
    koulutuksenAlkamiskausiuri: Option[String] = None,
    hakuVuosi: Option[Int] = Some(VUOSI),
    hakuKausi: Option[String] = Some(KOULUTUKSEN_ALKAMISKAUSIURI),
    tila: Option[String] = Some("julkaistu"),
    kohdejoukonTarkenneKoodiuri: Option[String] = None,
    koulutuksenTarkkaAlkamisaika: Option[java.time.OffsetDateTime] = None
  ): Unit = {
    val alkamisaikaStr = koulutuksenTarkkaAlkamisaika.map(_.format(SECONDS_TZ_FORMATTER))
    db.run(
      sqlu"""INSERT INTO gen.gen_haku VALUES(
          $hakuOid,
          'hakutapa_01#1',
          'Yhteishaku',
          'Gemensamma',
          'Joint application',
          $kohdejoukkoKoodiuri,
          $koulutuksenAlkamisvuosi,
          $koulutuksenAlkamiskausiuri,
          $hakuVuosi,
          $hakuKausi,
          $tila,
          $kohdejoukonTarkenneKoodiuri,
          $alkamisaikaStr::timestamptz
          )""",
      "Insert test kk-haku"
    )
  }

  def insertHakemus(
    oppijanumero: String = OPPIJANUMERO,
    hakemusOid: String = HAKEMUS_OID,
    hakuOid: String = HAKU_OID,
    insertHenkilo: Boolean = true,
    insertHaku: Boolean = true,
    etunimet: Option[String] = Some(ETUNIMET),
    kutsumanimi: Option[String] = Some(KUTSUMANIMI),
    sukunimi: Option[String] = Some(SUKUNIMI),
    hetu: Option[String] = Some(HETU),
    kotikunta: Option[String] = Some(KOTIKUNTA),
    sukupuoli: Option[Int] = Some(SUKUPUOLI),
    asiointikieli: Option[Int] = None,
    kansalaisuusJson: Option[String] = Some(KANSALAISUUS_JSON),
    koulutusmarkkinointilupa: Option[Boolean] = Some(KOULUTUSMARKKINOINTILUPA),
    kiinnostunutOppisopimuksesta: Option[Boolean] = Some(KIINNOSTUNUT_OPPISOPIMUKSESTA),
    sahkoinenviestintalupa: Option[Boolean] = Some(SAHKOINENVIESTINTALUPA),
    valintatuloksenJulkaisulupa: Option[Boolean] = Some(VALINTATULOKSEN_JULKAISULUPA),
    jatetty: Option[java.time.OffsetDateTime] = Some(JATETTY),
    muokattu: Option[java.time.OffsetDateTime] = Some(MUOKATTU),
    // Vain uuden moduulin vastaukset. Rajapinta ei lue tätä; parametrilla testataan, että se lukee
    // pohjakoulutus_kk_lomaketta eikä tätä.
    pohjakoulutusKk: Option[String] = None,
    // Uuden ja vanhan moduulin pohjakoulutukset, jotka rajapinta palauttaa.
    pohjakoulutusKkLomake: Option[String] = None,
    lahiosoite: Option[String] = Some(LAHIOSOITE),
    postinumero: Option[String] = Some(POSTINUMERO),
    postitoimipaikka: Option[String] = Some(HELSINKI),
    asuinmaa: Option[String] = Some(SUOMI_KOODI),
    // Viimeisimmän version luontiaika, joka rajapinnassa näkyy viimeisenä muokkauksena. Sama lähde kuin Suressa.
    luotu: Option[java.time.OffsetDateTime] = Some(MUOKATTU),
    ulkKunta: Option[String] = None,
    poistettu: Option[Boolean] = Some(false),
    hakemusmaksunTila: Option[String] = None,
    // Hakemuksen kieli (Atarun lang).
    kieli: Option[String] = None
  ): Unit = {
    if (insertHenkilo) this.insertHenkilo(oppijanumero)
    if (insertHaku) this.insertHaku(hakuOid)

    val jatettyStr  = jatetty.map(_.format(SECONDS_TZ_FORMATTER))
    val muokattuStr = muokattu.map(_.format(SECONDS_TZ_FORMATTER))
    val luotuStr    = luotu.map(_.format(SECONDS_TZ_FORMATTER))

    db.run(
      sqlu"""INSERT INTO gen.gen_hakemus VALUES(
          $hakemusOid,
          $hakuOid,
          $oppijanumero,
          $lahiosoite,
          $postinumero,
          $postitoimipaikka,
          $asuinmaa,
          $EMAIL,
          $MATKAPUHELIN,
          $etunimet,
          $kutsumanimi,
          $sukunimi,
          $hetu,
          $kotikunta,
          $sukupuoli,
          $asiointikieli,
          $kansalaisuusJson::jsonb,
          $koulutusmarkkinointilupa,
          $kiinnostunutOppisopimuksesta,
          $sahkoinenviestintalupa,
          $valintatuloksenJulkaisulupa,
          $jatettyStr::timestamptz,
          $muokattuStr::timestamptz,
          $pohjakoulutusKk::jsonb,
          $luotuStr::timestamptz,
          $ulkKunta,
          $poistettu,
          $hakemusmaksunTila,
          $kieli,
          $pohjakoulutusKkLomake::jsonb)""",
      "Insert test kk-hakemus"
    )
  }

  def insertHakukohde(
    hakukohdeOid: String = HAKUKOHDE_OID,
    toteutusOid: String = TOTEUTUS_OID,
    jarjestyspaikkaOid: String = ORGANISAATIO_OID,
    organisaatioOid: Option[String] = Some(ORGANISAATIO_OID),
    // Oletuksena hakukohteella ei ole omaa alkamiskautta, kuten kk-hakukohteilla yleensä (haun alkamiskausi).
    koulutuksenAlkamisvuosi: Option[Int] = None,
    koulutuksenAlkamiskausiuri: Option[String] = None,
    tila: Option[String] = Some("julkaistu"),
    koulutuksenAlkamispaivamaara: Option[java.time.OffsetDateTime] = None,
    // Kouta-hakukohteen externalId, rajapinnan hakukohdeKkId.
    ulkoinenTunniste: Option[String] = None
  ): Unit = {
    val alkamispaivamaaraStr = koulutuksenAlkamispaivamaara.map(_.format(SECONDS_TZ_FORMATTER))
    db.run(
      sqlu"""INSERT INTO gen.gen_hakukohde VALUES(
          $hakukohdeOid,
          $toteutusOid,
          $jarjestyspaikkaOid,
          $organisaatioOid,
          $koulutuksenAlkamisvuosi,
          $koulutuksenAlkamiskausiuri,
          $tila,
          $alkamispaivamaaraStr::timestamptz,
          $ulkoinenTunniste)""",
      "Insert test kk-hakukohde"
    )
  }

  /** Hakukohde ilman järjestyspaikkaa, esim. julkaisematon kouta-hakukohde. */
  def poistaJarjestyspaikka(hakukohdeOid: String): Unit =
    db.run(
      sqlu"""UPDATE gen.gen_hakukohde SET jarjestyspaikka_oid = NULL WHERE hakukohde_oid = $hakukohdeOid""",
      "Remove test kk-hakukohde jarjestyspaikka"
    )

  def insertValintatapajonoKoodi(koodiuri: String, nimiFi: Option[String]): Unit = {
    val koodiarvo = koodiuri.stripPrefix("valintatapajono_")
    db.run(
      sqlu"""INSERT INTO pub.pub_dim_koodisto_valintatapajono VALUES($koodiuri, $koodiarvo, $nimiFi)""",
      "Insert test valintatapajono-koodi"
    )
  }

  def insertOhjausparametri(
    avain: String,
    arvo: Option[String] = None,
    aikaleima: Option[java.time.OffsetDateTime] = None,
    hakuOid: String = HAKU_OID,
    // Parametrin koko JSON-arvo; totuusarvoparametreilla (sijoittelu, jarjestetytHakutoiveet) "true"/"false".
    alkuperainenArvo: Option[String] = None
  ): Unit = {
    val aikaleimaStr = aikaleima.map(_.format(SECONDS_TZ_FORMATTER))
    db.run(
      sqlu"""INSERT INTO gen.gen_ohjausparametri_haku (haku_oid, avain, arvo, aikaleima, alkuperainen_arvo)
            VALUES($hakuOid, $avain, $arvo, $aikaleimaStr::timestamptz, $alkuperainenArvo::jsonb)""",
      "Insert test kk-ohjausparametri"
    )
  }

  /** Haku käyttää sijoittelua ja järjestettyjä hakutoiveita, jolloin hakutoiveiden väliset säännöt ovat käytössä. */
  def insertSijoitteluJaPriorisointi(hakuOid: String = HAKU_OID): Unit = {
    insertOhjausparametri("sijoittelu", hakuOid = hakuOid, alkuperainenArvo = Some("true"))
    insertOhjausparametri("jarjestetytHakutoiveet", hakuOid = hakuOid, alkuperainenArvo = Some("true"))
  }

  def insertValintarekisteriValintatapajono(
    valintatapajonoId: String = "vtj-1",
    eiVarasijatayttoa: Option[Boolean] = None,
    // Valintatapajonon prioriteetti hakukohteessa; merkitsevän jonon toissijainen järjestys.
    prioriteetti: Option[Int] = None
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_valintarekisteri_valintatapajono VALUES($valintatapajonoId, $eiVarasijatayttoa, $prioriteetti)""",
      "Insert test kk-valintarekisteri_valintatapajono"
    )
  }

  def insertValintaperusteValintatapajono(
    valintatapajonoId: String = "vtj-1",
    valintatapajonoTyyppi: Option[String] = None,
    valintatapajonoNimi: Option[String] = None
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_valintaperuste_valintatapajono VALUES(
          $valintatapajonoId, $valintatapajonoTyyppi, $valintatapajonoNimi
        )""",
      "Insert test kk-valintaperuste_valintatapajono"
    )
  }

  def insertValintarekisteri(
    hakemusOid: String = HAKEMUS_OID,
    hakukohdeOid: String = HAKUKOHDE_OID,
    valintatapajonoId: String = "vtj-1",
    maksunTila: Option[String] = None,
    valinnanTila: Option[String] = None,
    hyvaksyttyjajulkaistu: Option[java.time.OffsetDateTime] = None,
    julkaistavissa: Option[Boolean] = Some(true),
    varasijanNumero: Option[Int] = None,
    // Jonosijan prioriteetti eli hakutoiveen numero; ei vaikuta merkitsevän jonon valintaan.
    prioriteetti: Option[Int] = None,
    pisteet: Option[BigDecimal] = None,
    ehdollistiHyvaksyttavissa: Option[Boolean] = None,
    ehtoKoodi: Option[String] = None,
    ehdollistiHyvaksyttavissaEhtoFi: Option[String] = None,
    ehdollistiHyvaksyttavissaEhtoSv: Option[String] = None,
    ehdollistiHyvaksyttavissaEhtoEn: Option[String] = None,
    hyvaksyttyHarkinnanvaraisesti: Option[Boolean] = None
  ): Unit = {
    val hyvaksyttyStr = hyvaksyttyjajulkaistu.map(_.format(SECONDS_TZ_FORMATTER))
    db.run(
      sqlu"""INSERT INTO gen.gen_valintarekisteri (
          hakukohde_oid, valintatapajono_id, hakemus_oid, maksun_tila,
          valinnan_tila, hyvaksyttyjajulkaistu,
          julkaistavissa, varasijan_numero, prioriteetti, pisteet,
          ehdollisesti_hyvaksyttavissa,
          ehdollisen_hyvaksymisen_ehto_koodi,
          ehdollisen_hyvaksymisen_ehto_fi,
          ehdollisen_hyvaksymisen_ehto_sv,
          ehdollisen_hyvaksymisen_ehto_en,
          hyvaksytty_harkinnanvaraisesti
        ) VALUES (
          $hakukohdeOid, $valintatapajonoId, $hakemusOid, $maksunTila,
          $valinnanTila, $hyvaksyttyStr::timestamptz,
          $julkaistavissa, $varasijanNumero, $prioriteetti, ${pisteet.map(_.doubleValue)},
          $ehdollistiHyvaksyttavissa,
          $ehtoKoodi,
          $ehdollistiHyvaksyttavissaEhtoFi,
          $ehdollistiHyvaksyttavissaEhtoSv,
          $ehdollistiHyvaksyttavissaEhtoEn,
          $hyvaksyttyHarkinnanvaraisesti
        )""",
      "Insert test kk-valintarekisteri"
    )
  }

  def insertKasittelymerkinta(
    requirement: String,
    state: Option[String],
    hakemusOid: String = HAKEMUS_OID,
    hakukohdeOid: String = HAKUKOHDE_OID
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_hakemus_kasittelymerkinnat VALUES(
          $hakemusOid, $hakukohdeOid, $requirement, $state
        )""",
      "Insert test kk-käsittelymerkintä"
    )
  }

  def insertToteutus(
    toteutusOid: String = TOTEUTUS_OID,
    koulutusOid: String = KOULUTUS_OID,
    koulutuksenAlkamisvuosi: Option[Int] = None,
    koulutuksenAlkamiskausiuri: Option[String] = None,
    koulutuksenTarkkaAlkamisaika: Option[java.time.OffsetDateTime] = None
  ): Unit = {
    val alkamisaikaStr = koulutuksenTarkkaAlkamisaika.map(_.format(SECONDS_TZ_FORMATTER))
    db.run(
      sqlu"""INSERT INTO gen.gen_toteutus VALUES(
          $toteutusOid,
          $koulutusOid,
          $koulutuksenAlkamisvuosi,
          $koulutuksenAlkamiskausiuri,
          $alkamisaikaStr::timestamptz)""",
      "Insert test kk-toteutus"
    )
  }

  def insertKoulutus(
    koulutusOid: String = KOULUTUS_OID,
    ulkoinenTunniste: Option[String] = None,
    koulutuksetKoodiuri: Option[String] = None,
    johtaaTutkintoon: Option[Boolean] = None,
    // Koutan koulutustyyppi; yhden paikan sääntö koskee vain yo- ja amk-koulutuksia.
    koulutustyyppi: Option[String] = None
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_koulutus VALUES(
          $koulutusOid, $ulkoinenTunniste, $koulutuksetKoodiuri::jsonb, $johtaaTutkintoon, $koulutustyyppi
        )""",
      "Insert test kk-koulutus"
    )
  }

  def insertHakutoive(
    hakemusOid: String = HAKEMUS_OID,
    hakukohdeOid: String = HAKUKOHDE_OID,
    hakutoivenumero: Int = 1,
    valintatieto: Option[String] = Some(VALINTATIETO),
    vastaanottotieto: Option[String] = Some(VASTAANOTTOTIETO),
    ilmoittautumisenTila: Option[String] = Some(ILMOITTAUTUMISEN_TILA),
    ensikertalainen: Option[Boolean] = None
  ): Unit = {
    db.run(
      sqlu"""INSERT INTO gen.gen_hakutoive VALUES(
          $hakemusOid,
          $hakukohdeOid,
          $hakutoivenumero,
          $valintatieto,
          $vastaanottotieto,
          $ilmoittautumisenTila,
          $ensikertalainen)""",
      "Insert test kk-hakutoive"
    )
  }

  def initSchema(): Unit = {
    val query = sqlu"""
          CREATE SCHEMA gen;
          CREATE SCHEMA pub;

          CREATE TABLE pub.pub_dim_koodisto_valintatapajono (
              koodiuri text NOT NULL,
              koodiarvo text NOT NULL PRIMARY KEY,
              nimi_fi  text
          );

          CREATE TABLE gen.gen_hakemus (
              hakemus_oid                    text NOT NULL PRIMARY KEY,
              haku_oid                       text,
              henkilo_oid                    text,
              lahiosoite                     text,
              postinumero                    text,
              postitoimipaikka               text,
              asuinmaa                       character varying,
              sahkoposti                     text,
              puhelin                        text,
              etunimet                       text,
              kutsumanimi                    text,
              sukunimi                       text,
              hetu                           text,
              kotikunta                      text,
              sukupuoli                      integer,
              asiointikieli                  integer,
              kansalaisuus                   jsonb,
              koulutusmarkkinointilupa       boolean,
              kiinnostunut_oppisopimuksesta  boolean,
              sahkoinenviestintalupa         boolean,
              valintatuloksen_julkaisulupa   boolean,
              jatetty                        timestamp with time zone,
              muokattu                       timestamp with time zone,
              pohjakoulutus_kk               jsonb,
              luotu                          timestamp with time zone,
              ulk_kunta                      text,
              poistettu                      boolean,
              hakemusmaksun_tila             text,
              kieli                          text,
              pohjakoulutus_kk_lomake        jsonb
          );

          CREATE TABLE gen.gen_henkilo (
              oppijanumero          text NOT NULL,
              henkilo_oid           text NOT NULL PRIMARY KEY,
              aidinkieli            text,
              syntymaaika           date,
              kaikki_kansalaisuudet jsonb,
              kansalaisuus          text,
              turvakielto           boolean,
              hetu                  text,
              etunimet              text,
              sukunimi              text,
              sukupuoli             integer
          );

          CREATE TABLE gen.gen_haku (
              haku_oid text NOT NULL PRIMARY KEY,
              hakutapakoodiuri text,
              haku_nimi_fi text,
              haku_nimi_sv text,
              haku_nimi_en text,
              kohdejoukko_koodiuri text,
              koulutuksen_alkamisvuosi integer,
              koulutuksen_alkamiskausiuri text,
              haku_vuosi integer,
              haku_kausi text,
              tila text,
              kohdejoukon_tarkenne_koodiuri text,
              koulutuksen_tarkka_alkamisaika timestamp with time zone
          );

          CREATE TABLE gen.gen_hakutoive(
              hakemus_oid text NOT NULL,
              hakukohde_oid text,
              hakutoivenumero bigint,
              valintatieto text,
              vastaanottotieto text,
              ilmoittautumisen_tila text,
              ensikertalainen boolean
          );

          CREATE TABLE gen.gen_hakukohde(
              hakukohde_oid text NOT NULL PRIMARY KEY,
              toteutus_oid text,
              jarjestyspaikka_oid text,
              organisaatio_oid text,
              koulutuksen_alkamisvuosi integer,
              koulutuksen_alkamiskausiuri text,
              tila text,
              koulutuksen_alkamispaivamaara timestamp with time zone,
              ulkoinen_tunniste text
          );

          CREATE TABLE gen.gen_toteutus(
              toteutus_oid text NOT NULL PRIMARY KEY,
              koulutus_oid text,
              koulutuksen_alkamisvuosi integer,
              koulutuksen_alkamiskausiuri text,
              koulutuksen_tarkka_alkamisaika timestamp with time zone
          );

          CREATE TABLE gen.gen_koulutus(
              koulutus_oid text NOT NULL PRIMARY KEY,
              ulkoinen_tunniste text,
              koulutukset_koodiuri jsonb,
              johtaa_tutkintoon boolean,
              koulutustyyppi text
          );

          CREATE TABLE gen.gen_valintaperuste_valintatapajono(
              valintatapajono_id text NOT NULL PRIMARY KEY,
              valintatapajono_tyyppi text,
              valintatapajono_nimi text
          );

          CREATE TABLE gen.gen_valintarekisteri(
              hakukohde_oid text,
              valintatapajono_id text,
              hakemus_oid text,
              maksun_tila text,
              valinnan_tila text,
              hyvaksyttyjajulkaistu timestamp with time zone,
              julkaistavissa boolean,
              varasijan_numero integer,
              prioriteetti integer,
              pisteet double precision,
              ehdollisesti_hyvaksyttavissa boolean,
              ehdollisen_hyvaksymisen_ehto_koodi text,
              ehdollisen_hyvaksymisen_ehto_fi text,
              ehdollisen_hyvaksymisen_ehto_sv text,
              ehdollisen_hyvaksymisen_ehto_en text,
              hyvaksytty_harkinnanvaraisesti boolean
          );

          CREATE TABLE gen.gen_ohjausparametri_haku(
              haku_oid text,
              avain text,
              arvo text,
              aikaleima timestamp with time zone,
              alkuperainen_arvo jsonb
          );

          CREATE TABLE gen.gen_valintarekisteri_valintatapajono(
              valintatapajono_id text NOT NULL PRIMARY KEY,
              ei_varasijatayttoa boolean,
              prioriteetti integer
          );

          CREATE TABLE gen.gen_ylioppilas(
              henkilo_oid text,
              on_ylioppilas boolean,
              valmistumis_vuosi integer
          );

          CREATE TABLE gen.gen_supa_suoritus_koski(
              henkilo_oid text,
              opiskeluoikeus_metadata jsonb,
              opiskeluoikeus_tila text,
              suoritus_entiteetin_tyyppi text,
              suoritus_koulusivistys_kieli jsonb
          );

          CREATE TABLE gen.gen_supa_tieto (
              hakemus_oid text NOT NULL,
              avain       text NOT NULL,
              arvo        text
          );

          CREATE TABLE gen.gen_hakemus_kasittelymerkinnat (
              hakemus_oid   text NOT NULL,
              hakukohde_oid text,
              requirement   text,
              state         text
          );
          """
    db.run(query, "Init KK Hakijat test schema")
  }
}
