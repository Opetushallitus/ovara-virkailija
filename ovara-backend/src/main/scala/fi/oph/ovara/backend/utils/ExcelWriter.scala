package fi.oph.ovara.backend.utils

import fi.oph.ovara.backend.domain.*
import fi.oph.ovara.backend.utils.Constants.*
import fi.oph.ovara.backend.utils.ExcelWriterUtils.*
import org.apache.poi.ss.usermodel.*
import org.apache.poi.ss.util.{CellRangeAddress, WorkbookUtil}
import org.apache.poi.xssf.streaming.{SXSSFSheet, SXSSFWorkbook}
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.slf4j.{Logger, LoggerFactory}

import java.time.LocalDateTime

case class CommonExcelParams(
  asiointikieli: String,
  translations: Map[String, String],
  parametrit: List[(String, Boolean | String | List[String] | Kielistetty | List[Kielistetty])],
  tulostusaika: LocalDateTime
)

object ExcelWriter {

  val LOG: Logger = LoggerFactory.getLogger("ExcelWriter")

  def countAloituspaikat(
    organisaationKoulutuksetToteutuksetHakukohteet: List[OrganisaationKoulutusToteutusHakukohde]
  ): Int = {
    val koulutuksetToteutuksetHakukohteet = organisaationKoulutuksetToteutuksetHakukohteet
    koulutuksetToteutuksetHakukohteet.flatMap(kth => kth.koulutusToteutusHakukohde.aloituspaikat).sum
  }

  def flattenHierarkiaHakukohteet(
    organisaatioHierarkiaWithHakukohteet: OrganisaatioHierarkiaWithHakukohteet
  ): List[OrganisaationKoulutusToteutusHakukohde] = {
    if (organisaatioHierarkiaWithHakukohteet.children.isEmpty) {
      organisaatioHierarkiaWithHakukohteet.hakukohteet
    } else {
      val childHakukohteet =
        organisaatioHierarkiaWithHakukohteet.children.flatMap(child => flattenHierarkiaHakukohteet(child))
      organisaatioHierarkiaWithHakukohteet.hakukohteet concat childHakukohteet
    }
  }

  def createOrganisaatioHeadingRow(
    sheet: Sheet,
    initialRowIndex: Int,
    indentedHeadingCellStyle: CellStyle,
    headingCellStyle: CellStyle,
    asiointikieli: String,
    hierarkiaWithHakukohteet: OrganisaatioHierarkiaWithHakukohteet,
    raporttiColumnTitlesWithIndex: List[(String, Int)]
  ): Int = {
    val hakukohteet = flattenHierarkiaHakukohteet(hierarkiaWithHakukohteet)

    if (hakukohteet.nonEmpty) {
      val row             = sheet.createRow(initialRowIndex)
      val updatedRowIndex = initialRowIndex + 1

      val orgNameCell = row.createCell(0)
      orgNameCell.setCellStyle(indentedHeadingCellStyle)

      val kielistettyNimi = hierarkiaWithHakukohteet.organisaatio_nimi(Kieli.withName(asiointikieli))

      orgNameCell.setCellValue(kielistettyNimi)

      raporttiColumnTitlesWithIndex.find((title, i) => title.startsWith("aloituspaikat")) match {
        case Some((t, index)) =>
          val aloituspaikatCell = row.createCell(index)
          aloituspaikatCell.setCellStyle(headingCellStyle)
          val aloituspaikat = countAloituspaikat(hakukohteet)
          aloituspaikatCell.setCellValue(aloituspaikat)
        case _ =>
      }
      updatedRowIndex
    } else {
      initialRowIndex
    }
  }

  private def addOrgSubHeading(
    sheet: Sheet,
    initialRowIndex: Int,
    orgSubHeadingCellStyle: CellStyle,
    organisaatioHierarkiaWithHakukohteet: OrganisaatioHierarkiaWithHakukohteet,
    asiointikieli: String
  ) = {
    val hakukohteet = flattenHierarkiaHakukohteet(organisaatioHierarkiaWithHakukohteet)

    if (hakukohteet.nonEmpty) {
      organisaatioHierarkiaWithHakukohteet.koulutustoimijaParent match {
        case Some(koulutustoimijaParent) =>
          val orgSubHeadingRow = sheet.createRow(initialRowIndex)
          val cell             = orgSubHeadingRow.createCell(0)
          cell.setCellStyle(orgSubHeadingCellStyle)
          val kielistettyNimi  = koulutustoimijaParent.organisaatio_nimi
          val kielistettyValue = kielistettyNimi(Kieli.withName(asiointikieli))
          cell.setCellValue(kielistettyValue)

          initialRowIndex + 1
        case _ => initialRowIndex
      }
    } else {
      initialRowIndex
    }
  }

  private def createKoulutuksetToteutuksetHakukohteetRow(
    sheet: Sheet,
    initialRowIndex: Int,
    cellStyle: CellStyle,
    hakukohteenNimiCellStyle: CellStyle,
    kth: KoulutusToteutusHakukohdeResult,
    asiointikieli: String,
    translations: Map[String, String]
  ) = {
    val hakukohteenTiedotRow = sheet.createRow(initialRowIndex)
    var cellIndex            = 0

    cellIndex = writeKielistettyToCell(
      row = hakukohteenTiedotRow,
      cellStyle = hakukohteenNimiCellStyle,
      cellIndex = cellIndex,
      kielistetty = kth.hakukohteenNimi,
      asiointikieli = asiointikieli
    )
    cellIndex =
      writeStrToCell(row = hakukohteenTiedotRow, cellStyle = cellStyle, cellIndex = cellIndex, str = kth.hakukohdeOid)

    cellIndex = writeOptionTilaToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeTila = kth.koulutuksenTila,
      translations = translations
    )
    cellIndex = writeOptionTilaToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeTila = kth.toteutuksenTila,
      translations = translations
    )
    cellIndex = writeOptionTilaToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeTila = kth.hakukohteenTila,
      translations = translations
    )
    cellIndex = writeOptionIntToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeInt = kth.aloituspaikat
    )
    cellIndex = writeOptionBooleanToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeBoolean = kth.onValintakoe,
      translations = translations
    )
    cellIndex = writeOptionBooleanToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeBoolean = kth.voiSuorittaaKaksoistutkinnon,
      translations = translations
    )
    cellIndex = writeOptionBooleanToCell(
      row = hakukohteenTiedotRow,
      cellStyle = cellStyle,
      cellIndex = cellIndex,
      maybeBoolean = kth.jarjestaaUrheilijanAmmKoulutusta,
      translations = translations
    )

    initialRowIndex + 1
  }

  def createKoulutuksetToteutuksetHakukohteetResultRows(
    workbook: Workbook,
    sheet: Sheet,
    hierarkiatWithHakukohteet: List[OrganisaatioHierarkiaWithHakukohteet],
    initialRowIndex: Int,
    headingCellStyle: CellStyle,
    bodyTextCellStyle: CellStyle,
    hakukohteenNimiTextCellStyle: CellStyle,
    headingFont: Font,
    subHeadingFont: Font,
    asiointikieli: String,
    raporttiColumnTitlesWithIndex: List[(String, Int)],
    raporttityyppi: String,
    translations: Map[String, String]
  ): Int = {
    var currentRowIndex = initialRowIndex

    if (hierarkiatWithHakukohteet.nonEmpty) {
      hierarkiatWithHakukohteet.foreach(orgHierarkiaWithResults => {
        var indent = 0
        if (orgHierarkiaWithResults.organisaatiotyypit.contains(OPPILAITOSORGANISAATIOTYYPPI)) {
          indent = 1
        } else if (orgHierarkiaWithResults.organisaatiotyypit.contains(TOIMIPISTEORGANISAATIOTYYPPI)) {
          indent = 2
        }

        val indentedHeadingCellStyle: CellStyle = workbook.createCellStyle()
        indentedHeadingCellStyle.setFont(headingFont)
        indentedHeadingCellStyle.setAlignment(HorizontalAlignment.LEFT)
        indentedHeadingCellStyle.setIndention(indent.toShort)

        val subHeadingCellStyle: CellStyle = workbook.createCellStyle()
        subHeadingCellStyle.setFont(subHeadingFont)
        subHeadingCellStyle.setAlignment(HorizontalAlignment.LEFT)
        subHeadingCellStyle.setIndention(indent.toShort)

        val updatedRowIndex = createOrganisaatioHeadingRow(
          sheet = sheet,
          initialRowIndex = currentRowIndex,
          indentedHeadingCellStyle = indentedHeadingCellStyle,
          headingCellStyle = headingCellStyle,
          asiointikieli = asiointikieli,
          hierarkiaWithHakukohteet = orgHierarkiaWithResults,
          raporttiColumnTitlesWithIndex = raporttiColumnTitlesWithIndex
        )
        currentRowIndex = updatedRowIndex

        if (
          raporttityyppi == OPPILAITOSRAPORTTI && orgHierarkiaWithResults.organisaatiotyypit
            .contains(OPPILAITOSORGANISAATIOTYYPPI)
        ) {
          val updatedRowIndex =
            addOrgSubHeading(sheet, currentRowIndex, subHeadingCellStyle, orgHierarkiaWithResults, asiointikieli)
          currentRowIndex = updatedRowIndex
        }

        if (
          raporttityyppi == TOIMIPISTERAPORTTI && orgHierarkiaWithResults.organisaatiotyypit
            .contains(TOIMIPISTEORGANISAATIOTYYPPI)
        ) {
          val updatedRowIndex =
            addOrgSubHeading(sheet, currentRowIndex, subHeadingCellStyle, orgHierarkiaWithResults, asiointikieli)
          currentRowIndex = updatedRowIndex
        }

        orgHierarkiaWithResults.hakukohteet.zipWithIndex.foreach((hakukohde, resultRowIndex) => {
          currentRowIndex = createKoulutuksetToteutuksetHakukohteetRow(
            sheet,
            currentRowIndex,
            bodyTextCellStyle,
            hakukohteenNimiTextCellStyle,
            hakukohde._2,
            asiointikieli,
            translations
          )
        })

        if (orgHierarkiaWithResults.children.nonEmpty) {
          val updatedRowIndex = createKoulutuksetToteutuksetHakukohteetResultRows(
            workbook,
            sheet,
            orgHierarkiaWithResults.children,
            currentRowIndex,
            headingCellStyle,
            bodyTextCellStyle,
            hakukohteenNimiTextCellStyle,
            headingFont,
            subHeadingFont,
            asiointikieli,
            raporttiColumnTitlesWithIndex,
            raporttityyppi,
            translations
          )
          currentRowIndex = updatedRowIndex
        }
      })
    }

    currentRowIndex
  }

  private def createHeadingFont(workbook: Workbook, headingCellStyle: CellStyle): Font = {
    val headingFont            = workbook.createFont()
    val dataformat: DataFormat = workbook.createDataFormat()
    headingFont.setFontHeightInPoints(12)
    headingFont.setBold(true)
    headingCellStyle.setFont(headingFont)
    headingCellStyle.setAlignment(HorizontalAlignment.LEFT)
    headingCellStyle.setDataFormat(dataformat.getFormat("text"))
    headingFont
  }

  private def createSubHeadingFont(workbook: Workbook): Font = {
    val subHeadingFont = workbook.createFont()
    subHeadingFont.setFontHeightInPoints(9)
    subHeadingFont.setItalic(true)
    subHeadingFont
  }

  private def createSummaryRowFont(workbook: Workbook): Font = {
    val subHeadingFont = workbook.createFont()
    subHeadingFont.setFontHeightInPoints(10)
    subHeadingFont.setBold(true)
    subHeadingFont
  }

  private def createBodyTextFont(workbook: Workbook, bodyTextCellStyle: CellStyle): Font = {
    val bodyTextFont = workbook.createFont()
    bodyTextFont.setFontHeightInPoints(10)

    bodyTextCellStyle.setFont(bodyTextFont)
    bodyTextCellStyle.setAlignment(HorizontalAlignment.LEFT)
    bodyTextFont
  }

  private def createNumericCellStyle(workbook: Workbook): CellStyle = {
    val numericCellStyle = workbook.createCellStyle()
    numericCellStyle.setDataFormat(workbook.createDataFormat().getFormat("0"))
    numericCellStyle
  }

  private def createBodyTextCellStyle(workbook: Workbook): CellStyle = {
    val bodyTextCellStyle = workbook.createCellStyle()
    val bodyTextFont      = createBodyTextFont(workbook, bodyTextCellStyle)
    bodyTextCellStyle.setWrapText(true)
    bodyTextCellStyle
  }

  private def createSummaryCellStyle(workbook: Workbook): CellStyle = {
    val summaryCellStyle = workbook.createCellStyle()
    val summaryFont      = createSummaryRowFont(workbook)
    summaryCellStyle.setFont(summaryFont)
    summaryCellStyle.setAlignment(HorizontalAlignment.RIGHT)
    summaryCellStyle
  }

  def writeKoulutuksetToteutuksetHakukohteetRaportti(
    hierarkiatWithResults: List[OrganisaatioHierarkiaWithHakukohteet],
    raporttityyppi: String,
    commonExcelParams: CommonExcelParams
  ): XSSFWorkbook = {
    val workbook: XSSFWorkbook = new XSSFWorkbook()
    try {
      LOG.info("Creating new KoulutuksetToteutuksetHakukohteetExcel from db results")
      val sheet: Sheet                            = workbook.createSheet()
      val headingCellStyle: CellStyle             = workbook.createCellStyle()
      val bodyTextCellStyle: CellStyle            = workbook.createCellStyle()
      val hakukohteenNimiTextCellStyle: CellStyle = workbook.createCellStyle()

      val headingFont    = createHeadingFont(workbook, headingCellStyle)
      val subHeadingFont = createSubHeadingFont(workbook)
      val bodyTextFont   = createBodyTextFont(workbook, bodyTextCellStyle)

      hakukohteenNimiTextCellStyle.setFont(bodyTextFont)
      hakukohteenNimiTextCellStyle.setAlignment(HorizontalAlignment.LEFT)
      hakukohteenNimiTextCellStyle.setIndention(2.toShort)

      val translations = commonExcelParams.translations
      workbook.setSheetName(
        0,
        WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
      )

      var currentRowIndex = 0
      val titles          = classOf[KoulutusToteutusHakukohdeResult].getDeclaredFields
        .map(_.getName)
        .toList

      val raporttiColumnTitlesWithIndex = titles.zipWithIndex

      currentRowIndex = createHeadingRow(
        sheet = sheet,
        translations = translations,
        currentRowIndex = currentRowIndex,
        fieldNames = titles,
        headingCellStyle = headingCellStyle
      )

      createKoulutuksetToteutuksetHakukohteetResultRows(
        workbook = workbook,
        sheet = sheet,
        hierarkiatWithHakukohteet = hierarkiatWithResults,
        initialRowIndex = currentRowIndex,
        headingCellStyle = headingCellStyle,
        bodyTextCellStyle = bodyTextCellStyle,
        hakukohteenNimiTextCellStyle = hakukohteenNimiTextCellStyle,
        headingFont = headingFont,
        subHeadingFont = subHeadingFont,
        asiointikieli = commonExcelParams.asiointikieli,
        raporttiColumnTitlesWithIndex = raporttiColumnTitlesWithIndex,
        raporttityyppi = raporttityyppi,
        translations = translations
      )

      // Erillinen välilehti hakuparametreille
      val parametritSheet: Sheet = workbook.createSheet()

      createHakuparametritSheet(
        commonExcelParams,
        workbook,
        parametritSheet,
        "raporttilista.koulutukset-toteutukset-hakukohteet"
      )

      // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
      raporttiColumnTitlesWithIndex.foreach { case (title, index) =>
        sheet.autoSizeColumn(index)
      }
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }

    workbook
  }

  private def createHakuparametritSheet(
    commonExcelParams: CommonExcelParams,
    workbook: Workbook,
    parametritSheet: Sheet,
    raportinNimi: String,
    tietosuojaohje: Boolean = false,
    sheetIndex: Int = 1
  ): Unit = {
    val translations = commonExcelParams.translations
    workbook.setSheetName(
      sheetIndex,
      WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.hakuparametrit", "raportti.hakuparametrit"))
    )
    // Striimaavassa workbookissa autoSizeColumn vaatii sarakkeiden seurannan etukäteen
    parametritSheet match {
      case sxssfSheet: SXSSFSheet => sxssfSheet.trackAllColumnsForAutoSizing()
      case _                      =>
    }
    val paramHeadingCellStyle: CellStyle = workbook.createCellStyle()
    createHeadingFont(workbook, paramHeadingCellStyle)

    var rowIndex = 0

    // raportin tiedot
    val headingRowRaportti = parametritSheet.createRow(rowIndex)
    val titleCell          = headingRowRaportti.createCell(0)
    titleCell.setCellStyle(paramHeadingCellStyle)
    titleCell.setCellValue(translations.getOrElse("raportti.perustiedot", "raportti.perustiedot"))

    rowIndex += 1
    val nimiRow    = parametritSheet.createRow(rowIndex)
    val keyCell1   = nimiRow.createCell(0)
    val valueCell1 = nimiRow.createCell(1)

    keyCell1.setCellValue(translations.getOrElse("raportti.raportin-nimi", "raportti.raportin-nimi"))
    valueCell1.setCellValue(translations.getOrElse(raportinNimi, ""))

    rowIndex += 1
    val aikaRow    = parametritSheet.createRow(rowIndex)
    val keyCell2   = aikaRow.createCell(0)
    val valueCell2 = aikaRow.createCell(1)
    keyCell2.setCellValue(translations.getOrElse("raportti.raportin-muodostussaika", "raportti.raportin-muodostusaika"))
    valueCell2.setCellValue(
      commonExcelParams.tulostusaika.format(LANGUAGE_FORMATTER_MAP(commonExcelParams.asiointikieli))
    )
    if (tietosuojaohje) {
      rowIndex += 1
      val tietosuojaRow         = parametritSheet.createRow(rowIndex)
      val tietosuojaOtsikkoCell = tietosuojaRow.createCell(0)
      tietosuojaOtsikkoCell.setCellValue(translations.getOrElse("raportti.tietosuojaohje", "raportti.tietosuojaohje"))
      val tietosuojaOhjeCell = tietosuojaRow.createCell(1)
      tietosuojaOhjeCell.setCellValue(
        translations.getOrElse("raportti.tietosuojaohje-teksti", "raportti.tietosuojaohje-teksti")
      )
    }
    rowIndex += 2

    // parametrien otsikkorivi
    val headingRowParametrit = parametritSheet.createRow(rowIndex)
    val keyCell              = headingRowParametrit.createCell(0)
    val valueCell            = headingRowParametrit.createCell(1)
    keyCell.setCellStyle(paramHeadingCellStyle)
    valueCell.setCellStyle(paramHeadingCellStyle)
    keyCell.setCellValue(translations.getOrElse("raportti.hakuehto", "raportti.hakuehto"))
    valueCell.setCellValue(translations.getOrElse("raportti.hakuarvo", "raportti.hakuarvo"))

    rowIndex += 1
    // hakuparametrit
    commonExcelParams.parametrit.foreach { case (key, value) =>
      val row       = parametritSheet.createRow(rowIndex)
      val keyCell   = row.createCell(0)
      val valueCell = row.createCell(1)
      keyCell.setCellValue(translations.getOrElse(s"raportti.$key", key))
      if (key == "kansalaisuus") {
        value match {
          case v: List[String] =>
            valueCell.setCellValue(
              v.map(valueString => ParameterUtils.getKansalaisuusluokkaTranslation(valueString, translations))
                .mkString(", ")
            )
          case _ =>
            valueCell.setCellValue(value.toString)
        }
      } else if (key == "tulostustapa") {
        value match {
          case v: String =>
            valueCell.setCellValue(translations.getOrElse(s"raportti.tulostustapa.$v", v))
        }
      } else {
        value match {
          case v: String =>
            valueCell.setCellValue(translations.getOrElse(s"raportti.$v", v))
          case v: Boolean =>
            val translatedValue = if (v) {
              translations.getOrElse("raportti.kylla", v.toString)
            } else {
              translations.getOrElse("raportti.ei", v.toString)
            }
            valueCell.setCellValue(translatedValue)
          case v: Kielistetty =>
            valueCell.setCellValue(getKielistettyCellValue(commonExcelParams.asiointikieli, v))
          case v: List[_] if v.forall(_.isInstanceOf[Kielistetty]) =>
            val kielistettyValues =
              v.asInstanceOf[List[Kielistetty]]
                .map(k => getKielistettyCellValue(commonExcelParams.asiointikieli, k))
                .mkString(", ")
            valueCell.setCellValue(kielistettyValues)
          case v: List[String] =>
            // etsitään käännös ja jos ei löydy (esim oidit) laitetaan alkuperäinen arvo sellaisenaan
            valueCell.setCellValue(
              v.map(valueString => translations.getOrElse(s"raportti.${valueString.toLowerCase}", valueString))
                .mkString(", ")
            )
          case _ =>
            valueCell.setCellValue(value.toString)
        }
      }
      rowIndex += 1
    }
    // sarakeleveys
    parametritSheet.autoSizeColumn(0)
    parametritSheet.autoSizeColumn(1)
  }

  private def writeKorkeakouluKoulutuksetToteutuksetHakukohteetKoulutuksittainRows(
    sheet: Sheet,
    bodyTextCellStyle: CellStyle,
    currentRowIndex: Int,
    korkeakouluKoulutuksetToteutuksetHakukohteetResults: Seq[KorkeakouluKoulutusToteutusHakukohdeResult],
    asiointikieli: String,
    translations: Map[String, String]
  ): Unit = {
    var rowIndex = currentRowIndex
    korkeakouluKoulutuksetToteutuksetHakukohteetResults.foreach(result => {
      val resultRow = sheet.createRow(rowIndex)
      rowIndex += 1
      var cellIndex = 0

      cellIndex =
        writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.oppilaitosJaToimipiste, asiointikieli)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuksenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutusOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuksenTila, translations)
      cellIndex = writeOptionKoodiToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuskoodi)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuksenUlkoinenTunniste)
      cellIndex = writeTutkinnonTasoToCell(resultRow, bodyTextCellStyle, cellIndex, result.tutkinnonTaso, translations)
      cellIndex =
        writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.opintojenLaajuus, asiointikieli)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutusOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenTila, translations)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenUlkoinenTunniste)
      cellIndex = writeKoulutuksenAlkamisaikaToCell(
        resultRow,
        bodyTextCellStyle,
        cellIndex,
        result.koulutuksenAlkamisaika,
        asiointikieli
      )
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohdeOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenTila, translations)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenUlkoinenTunniste)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.haunNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakuOid)
      cellIndex = writeOptionHakuaikaToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakuaika)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakutapa, asiointikieli)
      cellIndex = writeOptionIntToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenAloituspaikat)
      cellIndex = writeOptionIntToCell(resultRow, bodyTextCellStyle, cellIndex, result.ensikertalaistenAloituspaikat)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.valintaperuste, asiointikieli)
    })
  }

  private def writeKorkeakouluKoulutuksetToteutuksetHakukohteetToteutuksittainRows(
    sheet: Sheet,
    bodyTextCellStyle: CellStyle,
    currentRowIndex: Int,
    korkeakouluKoulutuksetToteutuksetHakukohteetResults: Seq[KorkeakouluKoulutusToteutusHakukohdeResult],
    asiointikieli: String,
    translations: Map[String, String]
  ): Unit = {
    var rowIndex = currentRowIndex
    korkeakouluKoulutuksetToteutuksetHakukohteetResults.foreach(result => {
      val resultRow = sheet.createRow(rowIndex)
      rowIndex += 1
      var cellIndex = 0

      cellIndex =
        writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.oppilaitosJaToimipiste, asiointikieli)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutusOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenTila, translations)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenUlkoinenTunniste)
      cellIndex = writeKoulutuksenAlkamisaikaToCell(
        resultRow,
        bodyTextCellStyle,
        cellIndex,
        result.koulutuksenAlkamisaika,
        asiointikieli
      )
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohdeOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenTila, translations)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenUlkoinenTunniste)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.haunNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakuOid)
      cellIndex = writeOptionHakuaikaToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakuaika)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakutapa, asiointikieli)
      cellIndex = writeOptionIntToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenAloituspaikat)
      cellIndex = writeOptionIntToCell(resultRow, bodyTextCellStyle, cellIndex, result.ensikertalaistenAloituspaikat)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.valintaperuste, asiointikieli)
    })
  }

  private def writeKorkeakouluKoulutuksetToteutuksetHakukohteetHakukohteittainRows(
    sheet: Sheet,
    bodyTextCellStyle: CellStyle,
    currentRowIndex: Int,
    korkeakouluKoulutuksetToteutuksetHakukohteetResults: Seq[KorkeakouluKoulutusToteutusHakukohdeResult],
    asiointikieli: String,
    translations: Map[String, String]
  ): Unit = {
    var rowIndex = currentRowIndex
    korkeakouluKoulutuksetToteutuksetHakukohteetResults.foreach(result => {
      val resultRow = sheet.createRow(rowIndex)
      rowIndex += 1
      var cellIndex = 0

      cellIndex =
        writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.oppilaitosJaToimipiste, asiointikieli)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohdeOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenTila, translations)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenUlkoinenTunniste)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.haunNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakuOid)
      cellIndex = writeOptionHakuaikaToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakuaika)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakutapa, asiointikieli)
      cellIndex = writeOptionIntToCell(resultRow, bodyTextCellStyle, cellIndex, result.hakukohteenAloituspaikat)
      cellIndex = writeOptionIntToCell(resultRow, bodyTextCellStyle, cellIndex, result.ensikertalaistenAloituspaikat)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.valintaperuste, asiointikieli)
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutusOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenTila, translations)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.toteutuksenUlkoinenTunniste)
      cellIndex = writeKoulutuksenAlkamisaikaToCell(
        resultRow,
        bodyTextCellStyle,
        cellIndex,
        result.koulutuksenAlkamisaika,
        asiointikieli
      )
      cellIndex = writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuksenNimi, asiointikieli)
      cellIndex = writeStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutusOid)
      cellIndex = writeOptionTilaToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuksenTila, translations)
      cellIndex = writeOptionKoodiToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuskoodi)
      cellIndex = writeOptionStrToCell(resultRow, bodyTextCellStyle, cellIndex, result.koulutuksenUlkoinenTunniste)
      cellIndex = writeTutkinnonTasoToCell(resultRow, bodyTextCellStyle, cellIndex, result.tutkinnonTaso, translations)
      cellIndex =
        writeKielistettyToCell(resultRow, bodyTextCellStyle, cellIndex, result.opintojenLaajuus, asiointikieli)

    })
  }

  def writeKorkeakouluKoulutuksetToteutuksetHakukohteetRaportti(
    korkeakouluKoulutuksetToteutuksetHakukohteetResults: Seq[KorkeakouluKoulutusToteutusHakukohdeResult],
    tulostustapa: String,
    commonExcelParams: CommonExcelParams
  ): XSSFWorkbook = {
    val workbook: XSSFWorkbook = new XSSFWorkbook()
    try {
      LOG.info("Creating new KkKoulutuksetToteutuksetHakukohteetExcel from db results")
      val sheet: Sheet                 = workbook.createSheet()
      val headingCellStyle: CellStyle  = workbook.createCellStyle()
      val bodyTextCellStyle: CellStyle = workbook.createCellStyle()

      createHeadingFont(workbook, headingCellStyle)
      createSubHeadingFont(workbook)
      createBodyTextFont(workbook, bodyTextCellStyle)

      val translations  = commonExcelParams.translations
      val asiointikieli = commonExcelParams.asiointikieli
      workbook.setSheetName(
        0,
        WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
      )

      var currentRowIndex = 0

      val raporttiColumnTitlesWithIndex = if (tulostustapa == "toteutuksittain") {
        val sorted =
          korkeakouluKoulutuksetToteutuksetHakukohteetResults.sortBy(resultRow =>
            (
              resultRow.oppilaitosJaToimipiste.get(Kieli.withName(asiointikieli)),
              resultRow.toteutuksenNimi.get(Kieli.withName(asiointikieli))
            )
          )

        val titles = classOf[KorkeakouluKoulutusToteutusHakukohdeResult].getDeclaredFields
          .map(_.getName)
          .toList
          .filter(title =>
            !List(
              "koulutuksenNimi",
              "koulutusOid",
              "koulutuksenTila",
              "koulutuskoodi",
              "koulutuksenUlkoinenTunniste",
              "opintojenLaajuus",
              "tutkinnonTaso"
            ).contains(title)
          )

        currentRowIndex = createHeadingRow(
          sheet = sheet,
          translations = translations,
          currentRowIndex = currentRowIndex,
          fieldNames = titles,
          headingCellStyle = headingCellStyle
        )

        writeKorkeakouluKoulutuksetToteutuksetHakukohteetToteutuksittainRows(
          sheet = sheet,
          bodyTextCellStyle = bodyTextCellStyle,
          currentRowIndex = currentRowIndex,
          korkeakouluKoulutuksetToteutuksetHakukohteetResults = sorted,
          asiointikieli = asiointikieli,
          translations = translations
        )

        titles.zipWithIndex
      } else if (tulostustapa == "hakukohteittain") {
        val sorted =
          korkeakouluKoulutuksetToteutuksetHakukohteetResults.sortBy(resultRow =>
            (
              resultRow.oppilaitosJaToimipiste.get(Kieli.withName(asiointikieli)),
              resultRow.hakukohteenNimi.get(Kieli.withName(asiointikieli))
            )
          )

        val titles = List(
          "oppilaitosJaToimipiste",
          "hakukohteenNimi",
          "hakukohdeOid",
          "hakukohteenTila",
          "hakukohteenUlkoinenTunniste",
          "haunNimi",
          "hakuOid",
          "hakuaika",
          "hakutapa",
          "hakukohteenAloituspaikat",
          "ensikertalaistenAloituspaikat",
          "valintaperuste",
          "toteutuksenNimi",
          "toteutusOid",
          "toteutuksenTila",
          "toteutuksenUlkoinenTunniste",
          "koulutuksenAlkamisaika",
          "koulutuksenNimi",
          "koulutusOid",
          "koulutuksenTila",
          "koulutuskoodi",
          "koulutuksenUlkoinenTunniste",
          "tutkinnonTaso",
          "opintojenLaajuus"
        )

        currentRowIndex = createHeadingRow(
          sheet = sheet,
          translations = translations,
          currentRowIndex = currentRowIndex,
          fieldNames = titles,
          headingCellStyle = headingCellStyle
        )

        writeKorkeakouluKoulutuksetToteutuksetHakukohteetHakukohteittainRows(
          sheet = sheet,
          bodyTextCellStyle = bodyTextCellStyle,
          currentRowIndex = currentRowIndex,
          korkeakouluKoulutuksetToteutuksetHakukohteetResults = sorted,
          asiointikieli = asiointikieli,
          translations = translations
        )

        titles.zipWithIndex
      } else {
        val sorted =
          korkeakouluKoulutuksetToteutuksetHakukohteetResults.sortBy(resultRow =>
            (
              resultRow.oppilaitosJaToimipiste.get(Kieli.withName(asiointikieli)),
              resultRow.koulutuksenNimi.get(Kieli.withName(asiointikieli))
            )
          )

        val titles = classOf[KorkeakouluKoulutusToteutusHakukohdeResult].getDeclaredFields
          .map(_.getName)
          .toList

        currentRowIndex = createHeadingRow(
          sheet = sheet,
          translations = translations,
          currentRowIndex = currentRowIndex,
          fieldNames = titles,
          headingCellStyle = headingCellStyle
        )

        writeKorkeakouluKoulutuksetToteutuksetHakukohteetKoulutuksittainRows(
          sheet = sheet,
          bodyTextCellStyle = bodyTextCellStyle,
          currentRowIndex = currentRowIndex,
          korkeakouluKoulutuksetToteutuksetHakukohteetResults = sorted,
          asiointikieli = asiointikieli,
          translations = translations
        )

        titles.zipWithIndex
      }

      // Erillinen välilehti hakuparametreille
      val parametritSheet: Sheet = workbook.createSheet()
      createHakuparametritSheet(
        commonExcelParams,
        workbook,
        parametritSheet,
        "raporttilista.kk-koulutukset-toteutukset-hakukohteet"
      )

      // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
      raporttiColumnTitlesWithIndex.foreach { case (title, index) =>
        sheet.autoSizeColumn(index)
      }
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }

    workbook
  }

  def createHeadingRow(
    sheet: Sheet,
    translations: Map[String, String],
    currentRowIndex: Int,
    fieldNames: List[String],
    headingCellStyle: CellStyle
  ): Int = {
    val headingRow = sheet.createRow(currentRowIndex)
    fieldNames.zipWithIndex.foreach((fieldName, index) => {
      val headingCell = headingRow.createCell(index)
      headingCell.setCellStyle(headingCellStyle)
      val translationKey = s"raportti.$fieldName"
      val translation    = translations.getOrElse(translationKey, translationKey)
      headingCell.setCellValue(translation)
    })

    currentRowIndex + 1
  }

  def createHeadingRowWithValintatapajonotAndYoArvosanat(
    sheet: Sheet,
    translations: Map[String, String],
    currentRowIndex: Int,
    fieldNames: List[String],
    origFieldNames: List[String],
    headingCellStyle: CellStyle
  ): Int = {
    val headingRow = sheet.createRow(currentRowIndex)
    fieldNames.zipWithIndex.foreach((fieldName, index) => {
      val headingCell = headingRow.createCell(index)
      headingCell.setCellStyle(headingCellStyle)
      val value = if (origFieldNames.contains(fieldName)) {
        val translationKey = s"raportti.$fieldName"
        translations.getOrElse(translationKey, translationKey)
      } else {
        fieldName
      }

      headingCell.setCellValue(value)
    })

    currentRowIndex + 1
  }

  private def writeToisenAsteenHakijatRows(
    sheet: Sheet,
    bodyTextCellStyle: CellStyle,
    currentRowIndex: Int,
    hakijoidenHakutoiveet: Seq[ToisenAsteenHakija],
    asiointikieli: String,
    translations: Map[String, String]
  ): Unit = {
    var rowIndex = currentRowIndex
    hakijoidenHakutoiveet.foreach(hakutoive => {
      val hakijanHakutoiveRow = sheet.createRow(rowIndex)
      rowIndex += 1
      var cellIndex = 0

      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hakijanSukunimi)
      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hakijanEtunimi)
      cellIndex =
        writeOptionBooleanToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.turvakielto, translations)

      cellIndex = writeKielistettyListToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.kansalaisuudet,
        asiointikieli
      )
      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.oppijanumero)
      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hakemusOid)
      cellIndex =
        writeKielistettyToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.oppilaitos, asiointikieli)
      cellIndex =
        writeKielistettyToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.toimipiste, asiointikieli)
      cellIndex = writeKielistettyToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.hakukohteenNimi,
        asiointikieli
      )
      cellIndex = writeIntToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.prioriteetti)
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.kaksoistutkintoKiinnostaa,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.urheilijatutkintoKiinnostaa,
        translations
      )
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.valintatieto,
        translations
      )
      cellIndex = writeOptionStrToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.varasija
      )
      cellIndex = writeOptionStrToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.kokonaispisteet
      )
      cellIndex = writeKielistettyToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.valintatapajonokohtainenTila,
        asiointikieli
      )
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.vastaanottotieto,
        translations
      )
      cellIndex =
        writeOptionLocalDateToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.viimVastaanottopaiva)
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.ilmoittautuminen,
        translations
      )
      cellIndex = writeOptionHarkinnanvaraisuusToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.harkinnanvaraisuus,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.soraAiempi,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.soraTerveys,
        translations
      )
      cellIndex = writeKielistettyToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.pohjakoulutus,
        asiointikieli
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.markkinointilupa,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.julkaisulupa,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.sahkoinenViestintalupa,
        translations
      )

      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.lahiosoite)
      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.postinumero)
      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.postitoimipaikka)
      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.sahkoposti)
    })
  }

  def writeToisenAsteenHakijatRaportti(
    hakijat: Seq[ToisenAsteenHakija],
    commonExcelParams: CommonExcelParams
  ): XSSFWorkbook = {
    val workbook: XSSFWorkbook = new XSSFWorkbook()
    LOG.info("Creating new ToisenAsteenHakijatExcel from db results")
    val sheet: Sheet = workbook.createSheet()
    val translations = commonExcelParams.translations
    workbook.setSheetName(
      0,
      WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
    )

    val headingCellStyle: CellStyle  = workbook.createCellStyle()
    val bodyTextCellStyle: CellStyle = workbook.createCellStyle()

    createHeadingFont(workbook, headingCellStyle)
    createBodyTextFont(workbook, bodyTextCellStyle)

    var currentRowIndex = 0

    val fieldNames: List[String] = classOf[ToisenAsteenHakija].getDeclaredFields.map(_.getName).toList
    val fieldNamesWithIndex      = fieldNames.zipWithIndex

    currentRowIndex = createHeadingRow(sheet, translations, currentRowIndex, fieldNames, headingCellStyle)

    writeToisenAsteenHakijatRows(
      sheet = sheet,
      bodyTextCellStyle = bodyTextCellStyle,
      currentRowIndex = currentRowIndex,
      hakijoidenHakutoiveet = hakijat,
      asiointikieli = commonExcelParams.asiointikieli,
      translations = translations
    )

    // Erillinen välilehti hakuparametreille
    val parametritSheet: Sheet = workbook.createSheet()
    createHakuparametritSheet(
      commonExcelParams,
      workbook,
      parametritSheet,
      "raporttilista.hakijat",
      tietosuojaohje = true
    )

    // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
    fieldNamesWithIndex.foreach { case (title, index) =>
      sheet.autoSizeColumn(index)
    }

    try {
      workbook
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }
  }

  def getHeadingFieldNames(
    naytaArvosanat: Boolean,
    naytaHetu: Boolean,
    naytaPostiosoite: Boolean,
    valintatapajonot: Seq[Valintatapajono],
    arvosanat: Seq[String]
  ): List[String] = {
    val optionallyShowableFields = List("hetu", "arvosanat") ::: POSTIOSOITEFIELDS

    val fieldNames =
      classOf[KkHakija].getDeclaredFields
        .map(_.getName)
        .toList

    val showableFieldNames = fieldNames.filter(fieldName => {
      !optionallyShowableFields.contains(fieldName) ||
      fieldName == "hetu" && naytaHetu ||
      POSTIOSOITEFIELDS.contains(
        fieldName
      ) && naytaPostiosoite ||
      fieldName == "arvosanat" && naytaArvosanat
    })

    (for (field <- showableFieldNames) yield {
      if (field == "valintatapajonot") {
        if (valintatapajonot.isEmpty) {
          List()
        } else {
          valintatapajonot.flatMap(valintatapajono => List(valintatapajono.valintatapajononNimi))
        }
      } else if (field == "arvosanat") {
        if (arvosanat.isEmpty) {
          List()
        } else {
          arvosanat
        }
      } else {
        List(field)
      }
    }).flatten
  }

  def createValintatapajonokohtainenTilaHeadingRow(
    workbook: Workbook,
    sheet: Sheet,
    translations: Map[String, String],
    currentRowIndex: Int,
    fieldNames: List[String],
    valintatapajonot: Seq[Valintatapajono],
    naytaHetu: Boolean
  ): Int = {
    val headingRow                  = sheet.createRow(currentRowIndex)
    val headingCellStyle: CellStyle = workbook.createCellStyle()
    createHeadingFont(workbook, headingCellStyle)
    headingCellStyle.setAlignment(HorizontalAlignment.CENTER)

    var headingColumnStartIndex = 0
    for (fieldName <- fieldNames.takeWhile(_ != "valintatapajonot")) {
      headingColumnStartIndex += 1
    }

    if (!naytaHetu) {
      headingColumnStartIndex -= 1
    }

    if (valintatapajonot.length > 1) {
      val firstRow              = currentRowIndex
      val lastRow               = currentRowIndex
      val headingColumnEndIndex = headingColumnStartIndex + valintatapajonot.length - 1

      sheet.addMergedRegion(new CellRangeAddress(firstRow, lastRow, headingColumnStartIndex, headingColumnEndIndex))
    }

    val headingCell = headingRow.createCell(headingColumnStartIndex)
    headingCell.setCellStyle(headingCellStyle)
    val translationKey = s"raportti.valintatapajonokohtainenTila"
    val value          = translations.getOrElse(translationKey, translationKey)
    headingCell.setCellValue(value)

    currentRowIndex + 1
  }

  private def writeKKHakijatRows(
    sheet: Sheet,
    bodyTextCellStyle: CellStyle,
    currentRowIndex: Int,
    hakijoidenHakutoiveet: Seq[KkHakija],
    asiointikieli: String,
    translations: Map[String, String],
    naytaArvosanat: Boolean,
    naytaHetu: Boolean,
    naytaPostiosoite: Boolean,
    distinctSortedValintatapajonotInQueryResult: Seq[Valintatapajono],
    allSortedYoKokeet: Seq[String]
  ): Unit = {
    var rowIndex = currentRowIndex
    hakijoidenHakutoiveet.foreach(hakutoive => {
      val hakijanHakutoiveRow = sheet.createRow(rowIndex)
      rowIndex += 1
      var cellIndex = 0

      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hakijanSukunimi)
      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hakijanEtunimi)
      cellIndex =
        writeOptionBooleanToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.turvakielto, translations)

      if (naytaHetu) {
        cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hetu)
      }

      cellIndex = writeOptionLocalDateToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.syntymaAika)
      cellIndex = writeKielistettyListToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.kansalaisuudet,
        asiointikieli
      )
      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.oppijanumero)
      cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.hakemusOid)
      cellIndex =
        writeKielistettyToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.toimipiste, asiointikieli)
      cellIndex = writeKielistettyToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.hakukohteenNimi,
        asiointikieli
      )
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.hakukelpoisuus,
        translations
      )
      if (hakutoive.prioriteetti < 0) {
        cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, "-")
      } else {
        cellIndex = writeIntToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.prioriteetti)
      }
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.valintatieto,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.ehdollisestiHyvaksytty,
        translations
      )
      cellIndex =
        writeOptionLocalDateToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.valintatiedonPvm)

      val hakutoiveValintatapajonot         = hakutoive.valintatapajonot.groupBy(_.valintatapajonoOid)
      val hakukohteenValinnanTilanKuvaukset = createHakutoiveenValintatapajonoWritableValues(
        hakutoiveValintatapajonot,
        distinctSortedValintatapajonotInQueryResult,
        translations
      )
      hakukohteenValinnanTilanKuvaukset.foreach {
        case Some(kielistettyValinnanTilanKuvaus) =>
          cellIndex = writeKielistettyToCell(
            hakijanHakutoiveRow,
            bodyTextCellStyle,
            cellIndex,
            kielistettyValinnanTilanKuvaus,
            asiointikieli
          )
        case None =>
          // Hakutoive ei kuulu tähän valintatapajonoon: jätetään solu luomatta muistin säästämiseksi
          cellIndex += 1
      }

      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.vastaanottotieto,
        translations
      )
      cellIndex =
        writeOptionLocalDateToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.viimVastaanottopaiva)
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.ensikertalainen,
        translations
      )
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.ilmoittautuminen,
        translations
      )
      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.pohjakoulutus)
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.maksuvelvollisuus,
        translations
      )
      cellIndex = writeOptionTranslationToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.hakemusmaksunTila,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.markkinointilupa,
        translations
      )
      cellIndex = writeOptionBooleanToCell(
        hakijanHakutoiveRow,
        bodyTextCellStyle,
        cellIndex,
        hakutoive.sahkoinenViestintalupa,
        translations
      )

      if (naytaPostiosoite) {
        cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.lahiosoite)
        cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.postinumero)
        cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.postitoimipaikka)
      }

      cellIndex =
        writeKielistettyToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.kotikunta, asiointikieli)
      cellIndex =
        writeKielistettyToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.asuinmaa, asiointikieli)
      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.puhelinnumero)
      cellIndex = writeOptionStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, hakutoive.sahkoposti)

      if (naytaArvosanat) {
        val hakutoiveArvosanat             = hakutoive.arvosanat
        val hakutoiveenArvosanatCellValues =
          createHakutoiveenArvosanatWritableValues(hakutoiveArvosanat, allSortedYoKokeet)
        hakutoiveenArvosanatCellValues.foreach {
          case Some(arvosanaValue) =>
            cellIndex = writeStrToCell(hakijanHakutoiveRow, bodyTextCellStyle, cellIndex, arvosanaValue)
          case None =>
            // Ei arvosanaa tästä yo-kokeesta: jätetään solu luomatta muistin säästämiseksi
            cellIndex += 1
        }
      }
    })
  }

  private def setKkHakijatColumnWidths(
    sheet: Sheet,
    headingRowIndex: Int,
    headingFieldNames: List[String],
    valintatapajonojenLkm: Int,
    yoKokeidenLkm: Int
  ): Unit = {
    val headingRow              = sheet.getRow(headingRowIndex)
    val valintatapajonoStart    = headingFieldNames.indexOf("valintatiedonPvm") + 1
    val valintatapajonoIndeksit =
      if (valintatapajonojenLkm > 0) valintatapajonoStart until valintatapajonoStart + valintatapajonojenLkm
      else Range(0, 0)
    val yoKoeStart = headingFieldNames.length - yoKokeidenLkm

    headingFieldNames.zipWithIndex.foreach { case (fieldName, index) =>
      // valintatapajonon sarakkeen otsikkona on jonon nimi
      val otsikonPituus  = Option(headingRow.getCell(index)).map(_.getStringCellValue.length).getOrElse(0)
      val sisallonLeveys =
        if (valintatapajonoIndeksit.contains(index)) {
          KK_HAKIJAT_VALINTATAPAJONON_SISALLON_LEVEYS
        } else if (index >= yoKoeStart) {
          // yo-arvosana on yksi kirjain, joten sarakkeen leveyden määrää otsikko (koekoodi)
          1
        } else {
          KK_HAKIJAT_SISALLON_LEVEYDET.getOrElse(fieldName, otsikonPituus)
        }
      val leveysMerkkeina = math.max(otsikonPituus, sisallonLeveys) + KK_HAKIJAT_SARAKKEEN_LISATILA
      sheet.setColumnWidth(index, math.min(leveysMerkkeina, EXCEL_MAX_SARAKELEVEYS) * 256)
    }
  }

  def writeKkHakijatRaportti(
    hakijoidenHakutoiveet: Seq[KkHakija],
    maybeNaytaYoArvosanat: Option[Boolean] = None,
    maybeNaytaHetu: Option[Boolean] = None,
    maybeNaytaPostiosoite: Option[Boolean] = None,
    yokokeet: Vector[Koodi],
    commonExcelParams: CommonExcelParams
  ): Workbook = {
    // Striimaava workbook
    val workbook: SXSSFWorkbook = new SXSSFWorkbook(null, 100, true, false)
    LOG.info("Creating new KkHakijatExcel from db results")
    val sheet: Sheet = workbook.createSheet()
    val translations = commonExcelParams.translations
    workbook.setSheetName(
      0,
      WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
    )

    val headingCellStyle: CellStyle  = workbook.createCellStyle()
    val bodyTextCellStyle: CellStyle = workbook.createCellStyle()

    createHeadingFont(workbook, headingCellStyle)
    createBodyTextFont(workbook, bodyTextCellStyle)

    var currentRowIndex = 0

    val naytaArvosanat   = maybeNaytaYoArvosanat.getOrElse(false)
    val naytaHetu        = maybeNaytaHetu.getOrElse(false)
    val naytaPostiosoite = maybeNaytaPostiosoite.getOrElse(false)

    val distinctSortedValintatapajonotInQueryResult =
      hakijoidenHakutoiveet.flatMap(_.valintatapajonot).distinctBy(_.valintatapajonoOid).sortBy(_.valintatapajononNimi)

    val allYoKokeet = yokokeet.map(k => k.koodiarvo)

    val headingFieldNames =
      getHeadingFieldNames(
        naytaArvosanat,
        naytaHetu,
        naytaPostiosoite,
        distinctSortedValintatapajonotInQueryResult,
        allYoKokeet
      )

    val fieldNames: List[String] = classOf[KkHakija].getDeclaredFields.map(_.getName).toList

    if (distinctSortedValintatapajonotInQueryResult.nonEmpty) {
      currentRowIndex = createValintatapajonokohtainenTilaHeadingRow(
        workbook,
        sheet,
        translations,
        currentRowIndex,
        fieldNames,
        distinctSortedValintatapajonotInQueryResult,
        naytaHetu
      )
    }

    val headingRowIndex = currentRowIndex
    currentRowIndex = createHeadingRowWithValintatapajonotAndYoArvosanat(
      sheet,
      translations,
      currentRowIndex,
      headingFieldNames,
      fieldNames,
      headingCellStyle
    )

    // Kiinteät sarakeleveydet
    setKkHakijatColumnWidths(
      sheet = sheet,
      headingRowIndex = headingRowIndex,
      headingFieldNames = headingFieldNames,
      valintatapajonojenLkm = distinctSortedValintatapajonotInQueryResult.length,
      yoKokeidenLkm = if (naytaArvosanat) allYoKokeet.length else 0
    )

    writeKKHakijatRows(
      sheet = sheet,
      bodyTextCellStyle = bodyTextCellStyle,
      currentRowIndex = currentRowIndex,
      hakijoidenHakutoiveet = hakijoidenHakutoiveet,
      asiointikieli = commonExcelParams.asiointikieli,
      translations = translations,
      naytaArvosanat = naytaArvosanat,
      naytaHetu = naytaHetu,
      naytaPostiosoite = naytaPostiosoite,
      distinctSortedValintatapajonotInQueryResult = distinctSortedValintatapajonotInQueryResult,
      allSortedYoKokeet = allYoKokeet
    )

    // yo-kokeiden selitteet jos yo-arvosanat näkyvissä
    if (naytaArvosanat) {
      val yoKokeetSheet: SXSSFSheet = workbook.createSheet()
      yoKokeetSheet.trackAllColumnsForAutoSizing()
      workbook.setSheetName(
        1,
        WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yo-kokeet", "raportti.yo-kokeet"))
      )
      var yokokeetRowIndex = 0
      // otsikkorivi
      val yoKoeTitles = List("yokoelyhenne", "yokoeselite")
      yokokeetRowIndex = createHeadingRow(yoKokeetSheet, translations, yokokeetRowIndex, yoKoeTitles, headingCellStyle)
      // yo-kokeiden selitteet koodistosta
      val yoKoeCellStyle        = createBodyTextCellStyle(workbook)
      val yoKoeNumericCellStyle = createNumericCellStyle(workbook)
      yokokeet.foreach { yokoe =>
        val row       = yoKokeetSheet.createRow(yokokeetRowIndex)
        val yoRowData = List(
          yokoe.koodiarvo,
          yokoe.koodinimi(Kieli.withName(commonExcelParams.asiointikieli))
        )
        createRowCells(yoRowData, row, workbook, yoKoeCellStyle, Some(yoKoeNumericCellStyle))
        yokokeetRowIndex += 1
      }
      // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
      yoKoeTitles.zipWithIndex.foreach { case (title, index) =>
        yoKokeetSheet.autoSizeColumn(index)
      }
    }

    // Erillinen välilehti hakuparametreille
    val parametriSheetIndex    = if (naytaArvosanat) 2 else 1
    val parametritSheet: Sheet = workbook.createSheet()
    createHakuparametritSheet(
      commonExcelParams,
      workbook,
      parametritSheet,
      "raporttilista.kk-hakijat",
      true,
      parametriSheetIndex
    )

    try {
      workbook
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }
  }

  def writeHakeneetHyvaksytytVastaanottaneetRaportti[
    T <: HakeneetHyvaksytytVastaanottaneetResult | HakeneetHyvaksytytVastaanottaneetHakukohteittain
  ](
    data: List[T],
    yksittaisetHakijat: Int,
    naytaHakutoiveet: Boolean,
    tulostustapa: String,
    commonExcelParams: CommonExcelParams
  ): XSSFWorkbook = {
    val workbook: XSSFWorkbook = new XSSFWorkbook()
    LOG.info("Creating new HakeneetHyvaksytytVastaanottaneet excel from db results")
    val sheet: Sheet = workbook.createSheet()
    val translations = commonExcelParams.translations
    workbook.setSheetName(
      0,
      WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
    )

    val headingCellStyle: CellStyle = workbook.createCellStyle()
    val headingFont                 = createHeadingFont(workbook, headingCellStyle)

    var currentRowIndex = 0

    val otsikko = tulostustapa match {
      case "hakukohteittain"       => List("hakukohde", "organisaatio", "haku")
      case "oppilaitoksittain"     => List("oppilaitos")
      case "toimipisteittain"      => List("toimipiste")
      case "koulutustoimijoittain" => List("koulutustoimija")
      case "koulutusaloittain"     => List("koulutusala")
    }

    val fieldNames =
      if (naytaHakutoiveet)
        otsikko ++ HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES ++ HAKUTOIVEET_TITLES
      else
        otsikko ++ HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES
    val fieldNamesWithIndex = fieldNames.zipWithIndex

    currentRowIndex = createHeadingRow(sheet, translations, currentRowIndex, fieldNames, headingCellStyle)

    data.foreach { item =>
      val dataRow = sheet.createRow(currentRowIndex)
      val rowData = item match {
        case result: HakeneetHyvaksytytVastaanottaneetResult =>
          List(
            result.otsikko(Kieli.withName(commonExcelParams.asiointikieli)),
            result.hakijat,
            result.ensisijaisia,
            result.varasija,
            result.hyvaksytyt,
            result.vastaanottaneet,
            result.lasna,
            result.poissa,
            result.ilmYht,
            result.aloituspaikat
          ) ++ generateHakutoiveet(naytaHakutoiveet, item)
        case hakukohteittain: HakeneetHyvaksytytVastaanottaneetHakukohteittain =>
          List(
            hakukohteittain.hakukohdeNimi(Kieli.withName(commonExcelParams.asiointikieli)),
            hakukohteittain.organisaatioNimi(Kieli.withName(commonExcelParams.asiointikieli)),
            hakukohteittain.hakuNimi(Kieli.withName(commonExcelParams.asiointikieli)),
            hakukohteittain.hakijat,
            hakukohteittain.ensisijaisia,
            hakukohteittain.varasija,
            hakukohteittain.hyvaksytyt,
            hakukohteittain.vastaanottaneet,
            hakukohteittain.lasna,
            hakukohteittain.poissa,
            hakukohteittain.ilmYht,
            hakukohteittain.aloituspaikat
          ) ++ generateHakutoiveet(naytaHakutoiveet, hakukohteittain)
      }
      if (tulostustapa == "hakukohteittain") {
        createHakukohteittainRowCells(rowData, dataRow, workbook, createBodyTextCellStyle(workbook))
      } else {
        createRowCells(rowData, dataRow, workbook, createBodyTextCellStyle(workbook))
      }
      currentRowIndex += 1
    }

    // yhteensä-rivi
    val summaryRow = sheet.createRow(currentRowIndex)
    if (tulostustapa == "hakukohteittain") {
      val summaryData = List("", "") ++ List(
        translations.getOrElse("raportti.yhteensa", "raportti.yhteensa"),
        data.map(_.hakijat).sum,
        data.map(_.ensisijaisia).sum,
        data.map(_.varasija).sum,
        data.map(_.hyvaksytyt).sum,
        data.map(_.vastaanottaneet).sum,
        data.map(_.lasna).sum,
        data.map(_.poissa).sum,
        data.map(_.ilmYht).sum,
        data.map(_.aloituspaikat).sum
      ) ++ generateHakutoiveetSum(data, naytaHakutoiveet)
      createHakukohteittainSummaryRowCells(summaryData, summaryRow, workbook, createSummaryCellStyle(workbook))
      currentRowIndex += 1
      // yksittäiset hakijat -rivi
      val hakijatSummaryRow  = sheet.createRow(currentRowIndex)
      val hakijatSummaryData = List(
        "",
        "", // 2 tyhjää solua rivin alkuun jotta summa tulee kohdalleen
        translations.getOrElse("raportti.yksittaiset-hakijat", "raportti.yksittaiset-hakijat"),
        yksittaisetHakijat
      )
      createHakukohteittainSummaryRowCells(
        hakijatSummaryData,
        hakijatSummaryRow,
        workbook,
        createSummaryCellStyle(workbook)
      )
    } else {
      val summaryData = List(
        translations.getOrElse("raportti.yhteensa", "raportti.yhteensa"),
        data.map(_.hakijat).sum,
        data.map(_.ensisijaisia).sum,
        data.map(_.varasija).sum,
        data.map(_.hyvaksytyt).sum,
        data.map(_.vastaanottaneet).sum,
        data.map(_.lasna).sum,
        data.map(_.poissa).sum,
        data.map(_.ilmYht).sum,
        data.map(_.aloituspaikat).sum
      ) ++ generateHakutoiveetSum(data, naytaHakutoiveet)

      createRowCells(summaryData, summaryRow, workbook, createSummaryCellStyle(workbook))
      currentRowIndex += 1
      // yksittäiset hakijat -rivi
      val hakijatSummaryRow  = sheet.createRow(currentRowIndex)
      val hakijatSummaryData =
        List(translations.getOrElse("raportti.yksittaiset-hakijat", "raportti.yksittaiset-hakijat"), yksittaisetHakijat)
      createRowCells(hakijatSummaryData, hakijatSummaryRow, workbook, createSummaryCellStyle(workbook))
    }

    // Erillinen välilehti hakuparametreille
    val parametritSheet: Sheet = workbook.createSheet()
    createHakuparametritSheet(
      commonExcelParams,
      workbook,
      parametritSheet,
      "raporttilista.hakeneet-hyvaksytyt-vastaanottaneet"
    )

    // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
    fieldNamesWithIndex.foreach { case (title, index) =>
      sheet.autoSizeColumn(index)
    }

    try {
      workbook
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }
  }

  private def generateHakutoiveet[
    T <: HakeneetHyvaksytytVastaanottaneetResult | HakeneetHyvaksytytVastaanottaneetHakukohteittain
  ](naytaHakutoiveet: Boolean, item: T) = {
    if (naytaHakutoiveet) {
      List(
        item.toive1,
        item.toive2,
        item.toive3,
        item.toive4,
        item.toive5,
        item.toive6,
        item.toive7
      )
    } else {
      List()
    }
  }

  private def generateHakutoiveetSum[
    T <: HakeneetHyvaksytytVastaanottaneetResult | HakeneetHyvaksytytVastaanottaneetHakukohteittain
  ](data: List[T], naytaHakutoiveet: Boolean) = {
    if (naytaHakutoiveet) {
      List(
        data.map(_.toive1).sum,
        data.map(_.toive2).sum,
        data.map(_.toive3).sum,
        data.map(_.toive4).sum,
        data.map(_.toive5).sum,
        data.map(_.toive6).sum,
        data.map(_.toive7).sum
      )
    } else {
      List()
    }
  }

  def writeKkHakeneetHyvaksytytVastaanottaneetRaportti[
    T <: KkHakeneetHyvaksytytVastaanottaneetResult | KkHakeneetHyvaksytytVastaanottaneetHakukohteittain
  ](
    data: List[T],
    yksittaisetHakijat: Int,
    ensikertalaisetYksittaisetHakijat: Int,
    maksuvelvollisetYksittaisetHakijat: Int,
    naytaHakutoiveet: Boolean,
    tulostustapa: String,
    commonExcelParams: CommonExcelParams
  ): XSSFWorkbook = {
    val workbook: XSSFWorkbook = new XSSFWorkbook()
    LOG.info("Creating new KkHakeneetHyvaksytytVastaanottaneet excel from db results")
    val sheet: Sheet  = workbook.createSheet()
    val translations  = commonExcelParams.translations
    val asiointikieli = commonExcelParams.asiointikieli
    workbook.setSheetName(
      0,
      WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
    )

    val headingCellStyle: CellStyle = workbook.createCellStyle()
    val headingFont                 = createHeadingFont(workbook, headingCellStyle)

    var currentRowIndex = 0

    if (tulostustapa == "hakukohteittain") {
      val otsikkorivi = List("hakukohde", "organisaatio", "haku")
        ++ KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES
        ++ KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_ALOITUSPAIKAT_TITLES
        ++ (
          if (naytaHakutoiveet)
            KK_HAKUTOIVEET_TITLES
          else
            List()
        )
      currentRowIndex = createHeadingRow(sheet, translations, currentRowIndex, otsikkorivi, headingCellStyle)
      val otsikotWithIndex = otsikkorivi.zipWithIndex
      data.foreach {
        // hakukohteittain tulostaessa tiedetään että data on tätä tyyppiä
        case item: KkHakeneetHyvaksytytVastaanottaneetHakukohteittain =>
          val dataRow = sheet.createRow(currentRowIndex)
          val rowData = List(
            item.hakukohdeNimi(Kieli.withName(asiointikieli)),
            item.organisaatioNimi(Kieli.withName(asiointikieli)),
            item.hakuNimi(Kieli.withName(asiointikieli)),
            item.hakijat,
            item.ensisijaisia,
            item.ensikertalaisia,
            item.hyvaksytyt,
            item.vastaanottaneet,
            item.lasna,
            item.poissa,
            item.ilmYht,
            item.maksuvelvollisia,
            item.valinnanAloituspaikat,
            item.aloituspaikat
          ) ++ (if (naytaHakutoiveet) {
                  List(
                    item.toive1,
                    item.toive2,
                    item.toive3,
                    item.toive4,
                    item.toive5,
                    item.toive6
                  )
                } else {
                  List()
                })
          createHakukohteittainRowCells(rowData, dataRow, workbook, createBodyTextCellStyle(workbook))
          currentRowIndex += 1
      }
      val summaryRow  = sheet.createRow(currentRowIndex)
      val summaryData = {
        // 2 tyhjää solua rivin alkuun jotta summa tulee kohdalleen
        List("", "") ++
          List(
            translations.getOrElse("raportti.yhteensa", "raportti.yhteensa"),
            data.map(_.hakijat).sum,
            data.map(_.ensisijaisia).sum,
            data.map(_.ensikertalaisia).sum,
            data.map(_.hyvaksytyt).sum,
            data.map(_.vastaanottaneet).sum,
            data.map(_.lasna).sum,
            data.map(_.poissa).sum,
            data.map(_.ilmYht).sum,
            data.map(_.maksuvelvollisia).sum,
            data.map(_.valinnanAloituspaikat).sum,
            data.map(_.aloituspaikat).sum
          ) ++ (if (naytaHakutoiveet) {
                  List(
                    data.map(_.toive1).sum,
                    data.map(_.toive2).sum,
                    data.map(_.toive3).sum,
                    data.map(_.toive4).sum,
                    data.map(_.toive5).sum,
                    data.map(_.toive6).sum
                  )
                } else {
                  List()
                })
      }
      createHakukohteittainSummaryRowCells(summaryData, summaryRow, workbook, createSummaryCellStyle(workbook))
      currentRowIndex += 1
      // yksittäiset hakijat -rivi
      val hakijatSummaryRow  = sheet.createRow(currentRowIndex)
      val hakijatSummaryData =
        List(
          "",
          "",
          translations.getOrElse("raportti.yksittaiset-hakijat", "raportti.yksittaiset-hakijat"),
          yksittaisetHakijat,
          "",
          ensikertalaisetYksittaisetHakijat,
          "",
          "",
          "",
          "",
          "",
          maksuvelvollisetYksittaisetHakijat
        )

      createHakukohteittainSummaryRowCells(
        hakijatSummaryData,
        hakijatSummaryRow,
        workbook,
        createSummaryCellStyle(workbook)
      )

      // Erillinen välilehti hakuparametreille
      val parametritSheet: Sheet = workbook.createSheet()
      createHakuparametritSheet(
        commonExcelParams,
        workbook,
        parametritSheet,
        "raporttilista.kk-hakeneet-hyvaksytyt-vastaanottaneet"
      )

      // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
      otsikotWithIndex.foreach { case (title, index) =>
        sheet.autoSizeColumn(index)
      }
    } else {
      // muut tulostustavat
      val otsikkoList = tulostustapa match {
        case "oppilaitoksittain"       => List("oppilaitos")
        case "toimipisteittain"        => List("toimipiste")
        case "koulutustoimijoittain"   => List("koulutustoimija")
        case "okm-ohjauksen-aloittain" => List("okm-ohjauksen-ala")
        case "hauittain"               => List("haku")
        case "hakukohderyhmittain"     => List("hakukohderyhma")
        case "kansalaisuuksittain"     => List("kansalaisuus")
      }

      val fieldNames =
        if (naytaHakutoiveet) {
          otsikkoList ++ KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES ++ (
            if (tulostustapa != "kansalaisuuksittain") KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_ALOITUSPAIKAT_TITLES
            else List()
          )
            ++ KK_HAKUTOIVEET_TITLES
        } else {
          otsikkoList ++ KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_COMMON_TITLES ++ (
            if (tulostustapa != "kansalaisuuksittain") KK_HAKENEET_HYVAKSYTYT_VASTAANOTTANEET_ALOITUSPAIKAT_TITLES
            else List()
          )
        }
      val fieldNamesWithIndex = fieldNames.zipWithIndex

      currentRowIndex = createHeadingRow(sheet, translations, currentRowIndex, fieldNames, headingCellStyle)

      data.foreach { case item: KkHakeneetHyvaksytytVastaanottaneetResult =>
        val dataRow = sheet.createRow(currentRowIndex)
        val rowData =
          List(
            item.otsikko(Kieli.withName(asiointikieli)),
            item.hakijat,
            item.ensisijaisia,
            item.ensikertalaisia,
            item.hyvaksytyt,
            item.vastaanottaneet,
            item.lasna,
            item.poissa,
            item.ilmYht,
            item.maksuvelvollisia
          ) ++ (if (tulostustapa != "kansalaisuuksittain") {
                  List(item.valinnanAloituspaikat, item.aloituspaikat)
                } else {
                  List()
                }) ++ (if (naytaHakutoiveet) {
                         List(
                           item.toive1,
                           item.toive2,
                           item.toive3,
                           item.toive4,
                           item.toive5,
                           item.toive6
                         )
                       } else {
                         List()
                       })
        createRowCells(rowData, dataRow, workbook, createBodyTextCellStyle(workbook))
        currentRowIndex += 1
      }

      if (!tulostustapa.equals("hakukohderyhmittain")) {
        // hakukohderyhmittäin tulostaessa ei lasketa rivien summaa
        createSummaryRow(translations, data, naytaHakutoiveet, sheet, currentRowIndex, workbook, tulostustapa)
        currentRowIndex += 1
      }

      // yksittäiset hakijat -rivi
      val hakijatSummaryRow  = sheet.createRow(currentRowIndex)
      val hakijatSummaryData =
        List(
          translations.getOrElse("raportti.yksittaiset-hakijat", "raportti.yksittaiset-hakijat"),
          yksittaisetHakijat,
          "",
          ensikertalaisetYksittaisetHakijat,
          "",
          "",
          "",
          "",
          "",
          maksuvelvollisetYksittaisetHakijat
        )

      createRowCells(hakijatSummaryData, hakijatSummaryRow, workbook, createSummaryCellStyle(workbook))

      // Erillinen välilehti hakuparametreille
      val parametritSheet: Sheet = workbook.createSheet()
      createHakuparametritSheet(
        commonExcelParams,
        workbook,
        parametritSheet,
        "raporttilista.kk-hakeneet-hyvaksytyt-vastaanottaneet"
      )

      // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
      fieldNamesWithIndex.foreach { case (title, index) =>
        sheet.autoSizeColumn(index)
      }
    }

    try {
      workbook
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }
  }

  def writeKorkeakouluPaatettavatOpiskeluoikeudetRaportti(
    opiskeluoikeudet: List[KkPaatettavaOpiskeluoikeus],
    commonExcelParams: CommonExcelParams
  ): XSSFWorkbook = {
    val workbook: XSSFWorkbook = new XSSFWorkbook()
    try {
      LOG.info("Creating new KkPaatettavatOpiskeluoikeudetExcel from db results")
      val translations                 = commonExcelParams.translations
      val asiointikieli                = commonExcelParams.asiointikieli
      val sheet: Sheet                 = workbook.createSheet()
      val headingCellStyle: CellStyle  = workbook.createCellStyle()
      val bodyTextCellStyle: CellStyle = workbook.createCellStyle()

      createHeadingFont(workbook, headingCellStyle)
      createSubHeadingFont(workbook)
      createBodyTextFont(workbook, bodyTextCellStyle)

      workbook.setSheetName(
        0,
        WorkbookUtil.createSafeSheetName(translations.getOrElse("raportti.yhteenveto", "raportti.yhteenveto"))
      )

      var currentRowIndex = 0

      val titleRow = sheet.createRow(currentRowIndex)

      val paatettavaTitleCell = titleRow.createCell(0)
      paatettavaTitleCell.setCellValue(
        translations.getOrElse("raportti.paatettava-opiskeluoikeus", "raportti.paatettava-opiskeluoikeus")
      )
      paatettavaTitleCell.setCellStyle(headingCellStyle)

      val vastaanotettuTitleCell = titleRow.createCell(12)
      vastaanotettuTitleCell.setCellValue(
        translations.getOrElse("raportti.vastaanotettu-opiskelupaikka", "raportti.vastaanotettu-opiskelupaikka")
      )
      vastaanotettuTitleCell.setCellStyle(headingCellStyle)

      // HUOM! Jos lisätään uusia sarakkeita, pitää tarvittaessa säätää myös otsikkosolujen leveys
      sheet.addMergedRegion(
        new CellRangeAddress(
          currentRowIndex,
          currentRowIndex,
          0,
          11
        )
      )
      sheet.addMergedRegion(
        new CellRangeAddress(
          currentRowIndex,
          currentRowIndex,
          12,
          20
        )
      )

      currentRowIndex += 1

      val fieldNames: List[String] = classOf[KkPaatettavaOpiskeluoikeus].getDeclaredFields.map(_.getName).toList
      val fieldNamesWithIndex      = fieldNames.zipWithIndex
      currentRowIndex = createHeadingRow(sheet, translations, currentRowIndex, fieldNames, headingCellStyle)

      opiskeluoikeudet.foreach { case item: KkPaatettavaOpiskeluoikeus =>
        val dataRow   = sheet.createRow(currentRowIndex)
        var cellIndex = 0
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.sukunimi)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.etunimet)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.kutsumanimi)
        cellIndex = writeOptionStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.hetu)
        cellIndex = writeOptionLocalDateToCell(dataRow, bodyTextCellStyle, cellIndex, Some(item.syntymaAika))
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.oppijanumero)
        cellIndex =
          writeKielistettyToCell(dataRow, bodyTextCellStyle, cellIndex, item.opiskeluoikeudenNimi, asiointikieli)
        cellIndex = writeOptionLocalDateToCell(dataRow, bodyTextCellStyle, cellIndex, item.opiskeluoikeudenPaattymispvm)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.opiskeluoikeudenViimeisinTila)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.opiskelijaAvain)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.opiskeluoikeusAvain)
        cellIndex =
          writeOptionBooleanToCell(dataRow, bodyTextCellStyle, cellIndex, Some(item.naytettyHakijalle), translations)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.hakemusOid)
        cellIndex = writeKielistettyToCell(dataRow, bodyTextCellStyle, cellIndex, item.hakukohdeNimi, asiointikieli)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.hakukohdeOid)
        cellIndex = writeKielistettyToCell(dataRow, bodyTextCellStyle, cellIndex, item.oppilaitosNimi, asiointikieli)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.oppilaitosOid)
        cellIndex =
          writeOptionLocalDateToCell(dataRow, bodyTextCellStyle, cellIndex, item.uudenOpiskeluoikeudenAlkamispvm)
        cellIndex = writeOptionLocalDateToCell(dataRow, bodyTextCellStyle, cellIndex, Some(item.vastaanottoAjankohta))
        cellIndex = writeKielistettyToCell(dataRow, bodyTextCellStyle, cellIndex, item.hakuNimi, asiointikieli)
        cellIndex = writeStrToCell(dataRow, bodyTextCellStyle, cellIndex, item.hakuOid)
        cellIndex =
          writeStrListToCell(dataRow, bodyTextCellStyle, cellIndex, item.koulutusluokitusKoodit.map(_.koodiArvo))
        currentRowIndex += 1
      }

      // Erillinen välilehti hakuparametreille
      val parametritSheet: Sheet = workbook.createSheet()
      createHakuparametritSheet(
        commonExcelParams,
        workbook,
        parametritSheet,
        "raporttilista.kk-paatettavat-opiskeluoikeudet",
        tietosuojaohje = true
      )

      // Asetetaan lopuksi kolumnien leveys automaattisesti leveimmän arvon mukaan
      fieldNamesWithIndex.foreach { case (title, index) =>
        sheet.autoSizeColumn(index)
      }
    } catch {
      case e: Exception =>
        LOG.error(s"Error creating excel: ${e.getMessage}")
        throw e
    }

    workbook
  }

  private def createSummaryRow(
    translations: Map[String, String],
    data: List[KkHakeneetHyvaksytytVastaanottaneetResult | KkHakeneetHyvaksytytVastaanottaneetHakukohteittain],
    naytaHakutoiveet: Boolean,
    sheet: Sheet,
    currentRowIndex: Int,
    workbook: Workbook,
    tulostustapa: String
  ): Unit = {
    // yhteensä-rivi
    val summaryRow = sheet.createRow(currentRowIndex)
    val emptyCells = if (tulostustapa == "hakukohteittain") {
      List("", "") // 2 tyhjää solua rivin alkuun jotta summa tulee kohdalleen
    } else {
      List()
    }
    val summaryData = {
      emptyCells ++
        List(
          translations.getOrElse("raportti.yhteensa", "raportti.yhteensa"),
          data.map(_.hakijat).sum,
          data.map(_.ensisijaisia).sum,
          data.map(_.ensikertalaisia).sum,
          data.map(_.hyvaksytyt).sum,
          data.map(_.vastaanottaneet).sum,
          data.map(_.lasna).sum,
          data.map(_.poissa).sum,
          data.map(_.ilmYht).sum,
          data.map(_.maksuvelvollisia).sum
        ) ++ (if (tulostustapa != "kansalaisuuksittain") {
                List(data.map(_.valinnanAloituspaikat).sum, data.map(_.aloituspaikat).sum)
              } else {
                List()
              }) ++ (if (naytaHakutoiveet) {
                       List(
                         data.map(_.toive1).sum,
                         data.map(_.toive2).sum,
                         data.map(_.toive3).sum,
                         data.map(_.toive4).sum,
                         data.map(_.toive5).sum,
                         data.map(_.toive6).sum
                       )
                     } else {
                       List()
                     })
    }
    if (tulostustapa == "hakukohteittain") {
      createHakukohteittainSummaryRowCells(summaryData, summaryRow, workbook, createSummaryCellStyle(workbook))
    } else {
      createRowCells(summaryData, summaryRow, workbook, createSummaryCellStyle(workbook))
    }
  }

  private def createRowCells(
    rowData: List[String | Int],
    row: Row,
    workbook: Workbook,
    firstCellStyle: CellStyle,
    maybeNumericCellStyle: Option[CellStyle] = None
  ): Unit = {
    val numericCellStyle = maybeNumericCellStyle.getOrElse(createNumericCellStyle(workbook))
    rowData.zipWithIndex.foreach { case (value, index) =>
      val cell = row.createCell(index)
      if (index == 0) {
        cell.setCellStyle(firstCellStyle)
      } else {
        cell.setCellStyle(numericCellStyle)
      }
      value match {
        case intValue: Int => cell.setCellValue(intValue)
        case _             => cell.setCellValue(value.toString)
      }
    }
  }

  private def createHakukohteittainRowCells(
    rowData: List[String | Int],
    row: Row,
    workbook: Workbook,
    firstCellStyle: CellStyle
  ): Unit = {
    val numericCellStyle = createNumericCellStyle(workbook)
    rowData.zipWithIndex.foreach { case (value, index) =>
      val cell = row.createCell(index)
      if (index < 3) {
        cell.setCellStyle(firstCellStyle)
      } else {
        cell.setCellStyle(numericCellStyle)
      }
      value match {
        case intValue: Int => cell.setCellValue(intValue)
        case _             => cell.setCellValue(value.toString)
      }
    }
  }

  private def createHakukohteittainSummaryRowCells(
    rowData: List[String | Int],
    row: Row,
    workbook: Workbook,
    headingCellStyle: CellStyle
  ): Unit = {
    val numericCellStyle = createNumericCellStyle(workbook)
    rowData.zipWithIndex.foreach { case (value, index) =>
      val cell = row.createCell(index)
      if (index == 2) {
        cell.setCellStyle(headingCellStyle)
      } else {
        cell.setCellStyle(numericCellStyle)
      }
      value match {
        case intValue: Int => cell.setCellValue(intValue)
        case _             => cell.setCellValue(value.toString)
      }
    }
  }
}
