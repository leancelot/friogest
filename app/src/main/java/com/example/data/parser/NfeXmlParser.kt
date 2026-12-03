package com.example.data.parser

import com.example.data.model.DraftImportItem
import com.example.data.model.ExpiryClassifier
import com.example.data.model.MeatCategory
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.io.StringReader
import java.util.UUID

data class NfeParseResult(
    val supplierName: String,
    val invoiceNumber: String,
    val items: List<DraftImportItem>
)

object NfeXmlParser {

    fun parse(inputStream: InputStream): NfeParseResult {
        val content = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseXmlString(content)
    }

    fun parseXmlString(xml: String): NfeParseResult {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var supplierName = ""
        var invoiceNumber = ""
        val items = mutableListOf<DraftImportItem>()

        var inIde = false
        var inEmit = false
        var inDet = false
        var inProd = false
        var inRastro = false

        var cProd = ""
        var cEan = ""
        var xProd = ""
        var uCom = ""
        var qCom = 0.0
        var nLote = ""
        var dVal = ""

        var currentTag = ""
        var eventType = parser.eventType

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    when (currentTag) {
                        "ide" -> inIde = true
                        "emit" -> inEmit = true
                        "det" -> {
                            inDet = true
                            cProd = ""
                            cEan = ""
                            xProd = ""
                            uCom = ""
                            qCom = 0.0
                            nLote = ""
                            dVal = ""
                        }
                        "prod" -> if (inDet) inProd = true
                        "rastro" -> if (inDet) inRastro = true
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        when {
                            inIde && currentTag == "nNF" && invoiceNumber.isEmpty() -> invoiceNumber = text
                            inEmit && currentTag == "xNome" && supplierName.isEmpty() -> supplierName = text
                            inProd && currentTag == "cProd" -> cProd = text
                            inProd && (currentTag == "cEAN" || currentTag == "cEANTrib") && cEan.isEmpty() -> {
                                if (!text.equals("SEM GTIN", ignoreCase = true)) cEan = text
                            }
                            inProd && currentTag == "xProd" -> xProd = text
                            inProd && currentTag == "uCom" -> uCom = text
                            inProd && currentTag == "qCom" -> qCom = text.replace(",", ".").toDoubleOrNull() ?: 0.0
                            inRastro && currentTag == "nLote" && nLote.isEmpty() -> nLote = text
                            inRastro && currentTag == "dVal" && dVal.isEmpty() -> dVal = text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "ide" -> inIde = false
                        "emit" -> inEmit = false
                        "rastro" -> inRastro = false
                        "prod" -> inProd = false
                        "det" -> {
                            if (xProd.isNotBlank()) {
                                val unitUpper = uCom.uppercase()
                                val isBox = unitUpper.contains("CX") || unitUpper.contains("CAIXA")
                                val isBale = unitUpper.contains("FD") || unitUpper.contains("FARDO")
                                val weightKg = if (!isBox && !isBale) qCom else 0.0
                                val boxCount = if (isBox) qCom.toLong().coerceAtLeast(1L) else 0L
                                val baleCount = if (isBale) qCom.toLong().coerceAtLeast(1L) else 0L
                                val defaultExpiry = ExpiryClassifier.startOfDayMillis(
                                    System.currentTimeMillis() + 30L * 86_400_000L
                                )
                                val parsedExpiry = ExpiryClassifier.parseDateBrOrIso(dVal) ?: defaultExpiry

                                items.add(
                                    DraftImportItem(
                                        localKey = UUID.randomUUID().toString(),
                                        productName = xProd.take(120),
                                        internalCode = cProd.ifBlank { "NF-${items.size + 1}" }.uppercase().take(32),
                                        barcode = cEan.take(64),
                                        lotNumber = nLote.ifBlank { "L-NF-${invoiceNumber.ifBlank { "01" }}" },
                                        expiryDateMillis = parsedExpiry,
                                        weightKg = weightKg,
                                        boxCount = boxCount,
                                        baleCount = baleCount,
                                        supplierName = supplierName.take(120),
                                        invoiceNumber = invoiceNumber.take(64),
                                        category = inferCategory(xProd)
                                    )
                                )
                            }
                            inDet = false
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }

        return NfeParseResult(
            supplierName = supplierName,
            invoiceNumber = invoiceNumber,
            items = items
        )
    }

    fun inferCategory(name: String): MeatCategory {
        val n = name.lowercase()
        return when {
            listOf("frango", "peito", "coxa", "sobrecoxa", "asa", "ave", "peru", "chester").any { it in n } -> MeatCategory.AVES
            listOf("suin", "suín", "porco", "lombo", "bisteca", "pernil", "bacon", "costelinha").any { it in n } -> MeatCategory.SUINO
            listOf("lingui", "salsicha", "presunto", "mortadela", "calabresa", "paio", "embut").any { it in n } -> MeatCategory.EMBUTIDOS
            listOf("figado", "fígado", "rim", "coracao", "coração", "bucho", "mocoto", "mocotó", "miud").any { it in n } -> MeatCategory.MIUDOS
            listOf("picanha", "alcatra", "contra", "patinho", "acem", "acém", "cupim", "maminha", "fraldinha", "bov", "carne", "costela").any { it in n } -> MeatCategory.BOVINO
            else -> MeatCategory.BOVINO
        }
    }
}
