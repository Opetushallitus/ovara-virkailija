package fi.oph.ovara.backend.repository

import fi.oph.ovara.backend.domain.{
  KKPaatettavaOpiskeluoikeusEntity,
  KKSitovastiVastaanottanut,
  YosHenkilo,
  YosValintarekisteriTiedot
}
import fi.oph.ovara.backend.raportointi.dto.KkPaatettavatOpiskeluoikeudetParams
import fi.oph.ovara.backend.utils.{ParametriKaannos, RepositoryUtils}
import org.slf4j.{Logger, LoggerFactory}
import org.springframework.stereotype.{Component, Repository}
import slick.dbio.Effect
import slick.jdbc.PostgresProfile.api.*
import slick.sql.SqlStreamingAction

@Component
@Repository
class KkPaatettavatOpiskeluoikeudetRepository extends Extractors {

  val LOG: Logger = LoggerFactory.getLogger(classOf[KkPaatettavatOpiskeluoikeudetRepository])

  // Yhden opiskeluoikeuden säädös on voimassa 1.8.2026 alkaen
  private val YOS_AIKAISIN_PAATTYMISPVM = "2026-07-31"
  def organisaatioNameQuery(
    oppilaitos: String
  ): SqlStreamingAction[Vector[ParametriKaannos], ParametriKaannos, Effect] = {

    val query = sql"""
       SELECT 'oppilaitos' AS param, organisaatio_nimi AS nimi
       FROM pub.pub_dim_organisaatio
       WHERE organisaatio_oid = $oppilaitos
      """.as[ParametriKaannos]
    LOG.debug(s"hakuParamNamesQuery: ${query.statements.head}")
    query
  }

  def opiskeluoikeudetQuery(
    organisaatioOids: List[String],
    oppijanumero: Option[String],
    opiskeluoikeudenTila: Option[String]
  ): SqlStreamingAction[Vector[KKPaatettavaOpiskeluoikeusEntity], KKPaatettavaOpiskeluoikeusEntity, Effect] = {
    val oppijanumeroQueryPart = oppijanumero
      .filterNot(_.isBlank)
      .map(o => s"""AND oo.henkilo_oid IN (
            SELECT kaikki.henkilo_oid FROM gen.gen_henkilo kaikki
            WHERE kaikki.oppijanumero IN (SELECT p.oppijanumero FROM gen.gen_henkilo p WHERE p.henkilo_oid = '$o'))""")
      .getOrElse("")
    val opiskeluOikeudenTilaQueryPart: String =
      opiskeluoikeudenTila
        .filterNot(_.isBlank)
        .map(t =>
          if (t.equals("paatettavissa"))
            "AND oo.virta_opiskeluoikeuden_tila in ('1', '2', '4')"
          // YOSin takia päätetyt: tila vielä aktiivinen, mutta loppu_pvm on YOSin mukainen päättymispäivä.
          // YOS on voimassa 1.8.2026 alkaen, joten sitä aiemmat loppupäivät voidaan karsia.
          // Vertailu YOSin mukaiseen päättymispäivään tehdään YosServicessä.
          else if (t.equals("paatetty"))
            s"""AND (oo.virta_opiskeluoikeuden_tila = '7'
                 OR (oo.virta_opiskeluoikeuden_tila IN ('1', '2', '4') AND oo.loppu_pvm >= '$YOS_AIKAISIN_PAATTYMISPVM'))"""
          else ""
        )
        .getOrElse("")
    val query = sql"""
        SELECT oo.henkilo_oid AS opiskelijaAvain,
          oo.virta_tunniste AS opiskeluoikeusAvain,
          oo.nimi_fi, oo.nimi_sv, oo.nimi_en,
          oo.alku_pvm,
          oo.loppu_pvm,
          oo.virta_opiskeluoikeuden_tila AS opiskeluoikeudenViimeisinTila,
          oo.koulutusaste,
          oo.koulutus_koodi AS koulutusKoodi,
          linkitetty.koulutusaste AS linkitettyKoulutusAste,
          linkitetty.virta_opiskeluoikeuden_tila AS linkitetynOpiskeluoikeudenTila,
          oo.myontaja,
          hlo.oppijanumero
        FROM gen.gen_opiskeluoikeus_kk oo
        INNER JOIN gen.gen_henkilo hlo ON hlo.henkilo_oid = oo.henkilo_oid
        LEFT JOIN gen.gen_opiskeluoikeus_kk linkitetty ON linkitetty.virta_tunniste = oo.liittyva_opiskeluoikeus_avain AND linkitetty.organisaatio_oid = oo.organisaatio_oid
        WHERE oo.yos IS TRUE AND oo.organisaatio_oid IN (#${RepositoryUtils.makeListOfValuesQueryStr(organisaatioOids)})
        #$oppijanumeroQueryPart #$opiskeluOikeudenTilaQueryPart
      """.as[KKPaatettavaOpiskeluoikeusEntity]
    LOG.debug(s"opiskeluoikeudetQuery: ${query.statements.head}")
    query
  }

  private def henkiloidenKaikkiOiditQueryStr(oppijanumerot: List[String]): String =
    s"""SELECT kaikki.henkilo_oid FROM gen.gen_henkilo kaikki
        WHERE kaikki.oppijanumero IN (${RepositoryUtils.makeListOfValuesQueryStr(oppijanumerot)})"""

  def vastaanottaneetQuery(
    henkiloOids: List[String]
  ): SqlStreamingAction[Vector[KKSitovastiVastaanottanut], KKSitovastiVastaanottanut, Effect] = {
    val query = sql"""
        SELECT hlo.oppijanumero,
          vr.hakemus_oid AS hakemusOid,
          vr.hakukohde_oid AS hakukohdeOid,
          hk.hakukohde_nimi_fi, hk.hakukohde_nimi_sv, hk.hakukohde_nimi_en,
          vr.vastaanotto_aikaleima as vastaanottoAjankohta,
          hk.haku_oid AS hakuOid,
          hk.koulutusasteet,
          haku.haku_nimi_fi, haku.haku_nimi_sv, haku.haku_nimi_en,
          org.organisaatio_oid,
          org.nimi_fi, org.nimi_sv, org.nimi_en,
          koulutus_koodit.koodit,
          hk.paatelty_alkamisajankohta,
          hk.paatelty_henkilokohtainen_suunnitelma
        FROM gen.gen_valintarekisteri vr
        INNER JOIN gen.gen_henkilo hlo ON hlo.henkilo_oid = vr.henkilo_oid
        INNER JOIN gen.gen_hakukohde hk ON vr.hakukohde_oid = hk.hakukohde_oid
        INNER JOIN gen.gen_haku haku on haku.haku_oid = hk.haku_oid
        INNER JOIN gen.gen_organisaatio org on org.organisaatio_oid = COALESCE(hk.oppilaitos_oid, hk.jarjestyspaikka_oid)
        LEFT JOIN gen.gen_toteutus tot on tot.toteutus_oid = hk.toteutus_oid
        LEFT JOIN gen.gen_koulutus koul on koul.koulutus_oid = tot.koulutus_oid
        LEFT JOIN LATERAL (SELECT json_agg(json_build_object(
              'koodiArvo', koodi.koodiarvo,
              'koodiUri', koodi.versioitu_koodiuri
            )) AS koodit
          FROM jsonb_array_elements_text(koul.koulutukset_koodiuri) AS ku
          JOIN gen.gen_koodi koodi ON koodi.versioitu_koodiuri = ku.value) AS koulutus_koodit ON TRUE
        WHERE hk.yos IS TRUE
        AND vr.ehdollisesti_hyvaksyttavissa IS FALSE
        AND vr.vastaanotto_tila = 'VASTAANOTTANUT_SITOVASTI'
        AND vr.henkilo_oid IN (#${henkiloidenKaikkiOiditQueryStr(henkiloOids)})
    """.as[KKSitovastiVastaanottanut]
    LOG.debug(s"sitovastiVastaanottaneetQuery: ${query.statements.head}")
    query
  }

  def henkilotQuery(
    henkiloOids: List[String],
    params: KkPaatettavatOpiskeluoikeudetParams
  ): SqlStreamingAction[Vector[YosHenkilo], YosHenkilo, Effect] = {
    val sukunimiQueryPart = params.sukunimi.filterNot(_.isBlank).map(s => s"AND h.sukunimi LIKE '%$s%'").getOrElse("")
    val etunimetQueryPart = params.etunimet.filterNot(_.isBlank).map(e => s"AND h.etunimet LIKE '%$e%'").getOrElse("")
    val hetuQueryPart     = params.hetu.filterNot(_.isBlank).map(h => s"AND h.hetu = '$h'").getOrElse("")
    val query             = sql"""
          SELECT h.sukunimi, h.etunimet, hakemus.kutsumanimi, h.hetu, h.syntymaaika, h.oppijanumero
          FROM gen.gen_henkilo h
          LEFT JOIN LATERAL (SELECT hak.kutsumanimi FROM gen.gen_hakemus hak
                             WHERE hak.kutsumanimi IS NOT NULL
                             AND hak.henkilo_oid IN (SELECT kaikki.henkilo_oid FROM gen.gen_henkilo kaikki
                                                     WHERE kaikki.oppijanumero = h.oppijanumero)
                             ORDER BY hak.jatetty DESC LIMIT 1)
                             hakemus on true
          WHERE h.oppijanumero IN (#${RepositoryUtils.makeListOfValuesQueryStr(henkiloOids)})
          AND h.on_master IS TRUE
          #$sukunimiQueryPart #$etunimetQueryPart #$hetuQueryPart
      """.as[YosHenkilo]
    LOG.debug(s"yosHenkilotQuery: ${query.statements.head}")
    query
  }

  /** henkiloOids ovat oppijanumeroita (master oid). Palauttaa tiedot henkilön kaikilla oideilla, henkilo_oidina oppijanumero. */
  def valintarekisteriYosQuery(
    henkiloOids: List[String]
  ): SqlStreamingAction[Vector[YosValintarekisteriTiedot], YosValintarekisteriTiedot, Effect] = {
    val query = sql"""
        SELECT hlo.oppijanumero, y.hakukohde_oid, y.hakemus_oid, y.paatelty_aloituspvm, y.virta_opiskeluikeus_id
        FROM gen.gen_valintarekisteri_yos y
        INNER JOIN gen.gen_henkilo hlo ON hlo.henkilo_oid = y.henkilo_oid
        WHERE y.henkilo_oid IN (#${henkiloidenKaikkiOiditQueryStr(henkiloOids)})
         """.as[YosValintarekisteriTiedot]
    LOG.debug(s"valintarekisteriYosQuery: ${query.statements.head}")
    query
  }
}
