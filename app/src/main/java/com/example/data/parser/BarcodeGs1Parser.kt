package com.example.data.parser

import java.util.Calendar

data class ParsedBarcodeData(
    val rawValue: String,
    val kind: BarcodeKind,
    val gtinOrEan: String? = null,
    val lotNumber: String? = null,
    val expiryDateMillis: Long? = null,
    val weightKg: Double? = null,
    val boxTrackingCode: String? = null,
    val danfeKey: String? = null,
    val invoiceNumber: String? = null
)

enum class BarcodeKind(val labelPt: String) {
    GS1_BOX("Etiqueta GS1-128 de Caixa"),
    EAN_VARIABLE_WEIGHT("EAN-13 Balança/Peso"),
    EAN_PRODUCT("Código de Barras do Produto"),
    DANFE_KEY("Chave de Acesso NF-e (44 dígitos)"),
    NFCE_QR("QR Code NFC-e / NF-e"),
    GENERIC_TRACKING("Código de Rastreio")
}

object BarcodeGs1Parser {

    fun parse(rawInput: String): ParsedBarcodeData {
        val raw = rawInput.trim().replace("\u001D", "|")
        if (raw.isEmpty()) {
            return ParsedBarcodeData(rawValue = "", kind = BarcodeKind.GENERIC_TRACKING)
        }

        // 1. NFC-e / NF-e QR Code URL containing chNFe=44 digits
        val qrKeyMatch = Regex("([0-9]{44})").find(raw)
        if ((raw.contains("http", ignoreCase = true) || raw.contains("chNFe", ignoreCase = true)) && qrKeyMatch != null) {
            val key = qrKeyMatch.groupValues[1]
            return ParsedBarcodeData(
                rawValue = raw,
                kind = BarcodeKind.NFCE_QR,
                danfeKey = key,
                invoiceNumber = extractNfeNumberFromKey(key)
            )
        }

        // 2. Pure 44-digit DANFE access key
        val digitsOnly = raw.filter { it.isDigit() }
        if (digitsOnly.length == 44 && raw.replace(" ", "").all { it.isDigit() }) {
            return ParsedBarcodeData(
                rawValue = digitsOnly,
                kind = BarcodeKind.DANFE_KEY,
                danfeKey = digitsOnly,
                invoiceNumber = extractNfeNumberFromKey(digitsOnly)
            )
        }

        // 3. GS1-128 with parentheses like (01)07891234567890(17)261231(10)LOTE01(3102)002450
        if (raw.contains("(01)") || raw.contains("(10)") || raw.contains("(17)") || raw.contains("(310")) {
            return parseParenthesizedGs1(raw)
        }

        // 4. Raw GS1-128 without parentheses (often starts with 01 + 14 digits)
        if (raw.length > 20 && raw.startsWith("01") && raw.substring(2, 16).all { it.isDigit() }) {
            val gs1Attempt = parseRawGs1(raw)
            if (gs1Attempt != null) return gs1Attempt
        }

        // 5. EAN-13 variable weight barcode (prefix 2 in Brazil retail/butcher scales)
        if (digitsOnly.length == 13 && raw.all { it.isDigit() } && digitsOnly.startsWith("2")) {
            val itemCode = digitsOnly.substring(1, 7).trimStart('0').ifEmpty { digitsOnly.substring(1, 7) }
            val valueDigits = digitsOnly.substring(7, 12).toDoubleOrNull()
            val inferredKg = valueDigits?.let { it / 1000.0 }
            return ParsedBarcodeData(
                rawValue = digitsOnly,
                kind = BarcodeKind.EAN_VARIABLE_WEIGHT,
                gtinOrEan = digitsOnly,
                weightKg = inferredKg,
                boxTrackingCode = itemCode
            )
        }

        // 6. Standard EAN-8, EAN-13, UPC-A, GTIN-14
        if (digitsOnly.length in listOf(8, 12, 13, 14) && raw.all { it.isDigit() }) {
            return ParsedBarcodeData(
                rawValue = digitsOnly,
                kind = BarcodeKind.EAN_PRODUCT,
                gtinOrEan = digitsOnly
            )
        }

        return ParsedBarcodeData(
            rawValue = raw,
            kind = BarcodeKind.GENERIC_TRACKING,
            boxTrackingCode = raw
        )
    }

    private fun extractNfeNumberFromKey(key44: String): String {
        if (key44.length != 44) return ""
        // Positions 25..33 (0-indexed) hold nNF (9 digits) in Brazilian NF-e access key
        return key44.substring(25, 34).trimStart('0').ifEmpty { key44.substring(25, 34) }
    }

    private fun parseParenthesizedGs1(raw: String): ParsedBarcodeData {
        var gtin: String? = null
        var lot: String? = null
        var expiry: Long? = null
        var weightKg: Double? = null
        var serial: String? = null

        val aiRegex = Regex("\\((\\d{2,4})\\)([^()|]+)")
        for (match in aiRegex.findAll(raw)) {
            val ai = match.groupValues[1]
            val value = match.groupValues[2].trim()
            when {
                ai == "01" || ai == "02" -> gtin = value.take(14)
                ai == "10" -> lot = value
                ai == "17" || ai == "15" -> expiry = parseYyMmDd(value)
                ai == "21" -> serial = value
                ai.startsWith("310") && ai.length == 4 -> {
                    val decimals = ai.last().digitToIntOrNull() ?: 0
                    val num = value.toDoubleOrNull()
                    if (num != null) {
                        weightKg = num / Math.pow(10.0, decimals.toDouble())
                    }
                }
            }
        }
        return ParsedBarcodeData(
            rawValue = raw,
            kind = BarcodeKind.GS1_BOX,
            gtinOrEan = gtin,
            lotNumber = lot,
            expiryDateMillis = expiry,
            weightKg = weightKg,
            boxTrackingCode = serial ?: raw
        )
    }

    private fun parseRawGs1(raw: String): ParsedBarcodeData? {
        var idx = 0
        var gtin: String? = null
        var lot: String? = null
        var expiry: Long? = null
        var weightKg: Double? = null
        var serial: String? = null
        val clean = raw.replace(" ", "")

        while (idx < clean.length) {
            if (clean[idx] == '|') {
                idx++
                continue
            }
            when {
                clean.startsWith("01", idx) && idx + 16 <= clean.length -> {
                    gtin = clean.substring(idx + 2, idx + 16)
                    idx += 16
                }
                clean.startsWith("17", idx) && idx + 8 <= clean.length -> {
                    expiry = parseYyMmDd(clean.substring(idx + 2, idx + 8))
                    idx += 8
                }
                clean.startsWith("15", idx) && idx + 8 <= clean.length -> {
                    if (expiry == null) expiry = parseYyMmDd(clean.substring(idx + 2, idx + 8))
                    idx += 8
                }
                clean.startsWith("11", idx) && idx + 8 <= clean.length -> {
                    idx += 8 // production date
                }
                clean.startsWith("310", idx) && idx + 10 <= clean.length -> {
                    val decimals = clean[idx + 3].digitToIntOrNull() ?: 2
                    val digits = clean.substring(idx + 4, idx + 10).toDoubleOrNull()
                    if (digits != null) {
                        weightKg = digits / Math.pow(10.0, decimals.toDouble())
                    }
                    idx += 10
                }
                clean.startsWith("10", idx) -> {
                    val end = clean.indexOf('|', idx + 2).let { if (it == -1) clean.length else it }
                    lot = clean.substring(idx + 2, end).take(20)
                    idx = end
                }
                clean.startsWith("21", idx) -> {
                    val end = clean.indexOf('|', idx + 2).let { if (it == -1) clean.length else it }
                    serial = clean.substring(idx + 2, end).take(30)
                    idx = end
                }
                else -> break
            }
        }

        if (gtin == null && lot == null && expiry == null && weightKg == null) return null
        return ParsedBarcodeData(
            rawValue = raw,
            kind = BarcodeKind.GS1_BOX,
            gtinOrEan = gtin,
            lotNumber = lot,
            expiryDateMillis = expiry,
            weightKg = weightKg,
            boxTrackingCode = serial ?: raw
        )
    }

    private fun parseYyMmDd(yymmdd: String): Long? {
        if (yymmdd.length != 6 || !yymmdd.all { it.isDigit() }) return null
        val yy = yymmdd.substring(0, 2).toIntOrNull() ?: return null
        val mm = yymmdd.substring(2, 4).toIntOrNull() ?: return null
        val dd = yymmdd.substring(4, 6).toIntOrNull() ?: return null
        if (mm !in 1..12 || dd !in 1..31) return null
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2000 + yy)
            set(Calendar.MONTH, mm - 1)
            set(Calendar.DAY_OF_MONTH, dd)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
