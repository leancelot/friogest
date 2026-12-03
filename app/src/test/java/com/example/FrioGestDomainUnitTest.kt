package com.example

import com.example.data.model.ExpiryClassifier
import com.example.data.model.ExpiryTier
import com.example.data.model.MeatCategory
import com.example.data.parser.BarcodeGs1Parser
import com.example.data.parser.BarcodeKind
import com.example.data.parser.NfeXmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrioGestDomainUnitTest {

    @Test
    fun `expiry classifier classifies 3 7 15 30 days and expired accurately`() {
        val now = 1_800_000_000_000L
        val dayMs = 86_400_000L

        assertEquals(ExpiryTier.EXPIRED, ExpiryClassifier.classify(now - 2 * dayMs, now))
        assertEquals(ExpiryTier.CRITICAL_3D, ExpiryClassifier.classify(now + 2 * dayMs, now))
        assertEquals(ExpiryTier.URGENT_7D, ExpiryClassifier.classify(now + 6 * dayMs, now))
        assertEquals(ExpiryTier.WARNING_15D, ExpiryClassifier.classify(now + 14 * dayMs, now))
        assertEquals(ExpiryTier.MONITOR_30D, ExpiryClassifier.classify(now + 28 * dayMs, now))
        assertEquals(ExpiryTier.SAFE, ExpiryClassifier.classify(now + 45 * dayMs, now))
    }

    @Test
    fun `gs1 parser extracts gtin lot expiry and weight`() {
        val parsed = BarcodeGs1Parser.parse("(01)07891234567890(17)261225(10)LOTE99(3102)001850")
        assertEquals(BarcodeKind.GS1_BOX, parsed.kind)
        assertEquals("07891234567890", parsed.gtinOrEan)
        assertEquals("LOTE99", parsed.lotNumber)
        assertNotNull(parsed.expiryDateMillis)
        assertEquals(18.50, parsed.weightKg ?: 0.0, 0.01)
    }

    @Test
    fun `danfe 44 digit key extracts invoice number`() {
        val key = "35261212345678000199550010000123451000123456"
        val parsed = BarcodeGs1Parser.parse(key)
        assertEquals(BarcodeKind.DANFE_KEY, parsed.kind)
        assertEquals(key, parsed.danfeKey)
        assertEquals("12345", parsed.invoiceNumber)
    }

    @Test
    fun `nfe xml parser extracts supplier invoice items and lot`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <nfeProc>
              <NFe>
                <infNFe>
                  <ide><nNF>4589</nNF></ide>
                  <emit><xNome>Frigorifico Boi Sul</xNome></emit>
                  <det nItem="1">
                    <prod>
                      <cProd>AC-10</cProd>
                      <cEAN>7891234567895</cEAN>
                      <xProd>Picanha Bovina Resfriada</xProd>
                      <uCom>KG</uCom>
                      <qCom>24.50</qCom>
                    </prod>
                    <rastro>
                      <nLote>L2026A</nLote>
                      <dVal>2026-12-30</dVal>
                    </rastro>
                  </det>
                </infNFe>
              </NFe>
            </nfeProc>
        """.trimIndent()

        val res = NfeXmlParser.parseXmlString(xml)
        assertEquals("Frigorifico Boi Sul", res.supplierName)
        assertEquals("4589", res.invoiceNumber)
        assertEquals(1, res.items.size)
        val item = res.items.first()
        assertEquals("AC-10", item.internalCode)
        assertEquals("7891234567895", item.barcode)
        assertEquals("L2026A", item.lotNumber)
        assertEquals(24.5, item.weightKg, 0.01)
        assertEquals(MeatCategory.BOVINO, item.category)
        assertTrue(item.expiryDateMillis > 0L)
    }
}
