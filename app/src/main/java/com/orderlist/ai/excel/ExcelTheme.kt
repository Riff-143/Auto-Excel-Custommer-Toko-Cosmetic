package com.orderlist.ai.excel

/**
 * Palette + typography of the generated workbook.
 *
 * It follows the layout of the shop's own recap file
 * (`Rekap_Belanja_Okta_Cideng_Rapi.xlsx`): navy customer band, blue table headers,
 * rose colour bands, light data rows and a soft green band for the totals.
 */
object ExcelTheme {
    const val FONT = "Calibri"

    /** Customer band, model bands and section titles. */
    const val NAVY = "203864"

    /** Table header row (`No / Size / Qty / Keterangan`). */
    const val TABLE_BLUE = "5B9BD5"

    /** Band above every colour (`WARNA: ...`) block. */
    const val COLOUR_BAND = "F4CCCC"

    /** Very light blue used by the data rows. */
    const val ROW_TINT = "F8FBFD"

    /** Soft green band of every total. */
    const val TOTAL_BG = "E2F0D9"
    const val TOTAL_TEXT = "375623"

    /** Amber for sections that still need a human check. */
    const val WARNING = "FFE699"
    const val WARNING_TEXT = "7A4E00"

    /** Row that still has to be verified. */
    const val REVIEW = "FCE4D6"

    const val BORDER = "BFBFBF"
    const val TEXT_DARK = "1F1F1F"
    const val TEXT_MUTED = "595959"
    const val WHITE = "FFFFFF"

    const val TITLE_SIZE = 16
    const val BAND_SIZE = 12
    const val SUB_BAND_SIZE = 10
    const val BODY_SIZE = 10
    const val SMALL_SIZE = 9
}
