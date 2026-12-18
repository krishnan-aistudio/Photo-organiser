/*
  FILE OVERVIEW
  Unit tests for the Document Organiser: reading office files and text (DocText) and the keyword
  categories (DocClassifier), including look-alikes that must not be mixed up.
*/

package com.promptphotos.app

import com.promptphotos.app.docs.DocCategory
import com.promptphotos.app.docs.DocClassifier
import com.promptphotos.app.docs.DocFinder
import com.promptphotos.app.docs.DocKind
import com.promptphotos.app.docs.DocText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocOrganiserTest {

    /** A zip file in memory with the given (part name, text) entries, like an office file. */
    private fun zip(vararg parts: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, body) in parts) {
                z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray()); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** Categories the rules give a file. */
    private fun cats(name: String, folder: String = "", text: String = "") =
        DocClassifier.classify(name, folder, text).categories

    // Test: File extensions map to the right kind (PDF, Word, Excel, Slides, Text) and MIME type; others are not documents.
    @Test fun kinds() {
        assertEquals(DocKind.PDF, DocText.kindOf("Statement.PDF"))
        assertEquals(DocKind.EXCEL, DocText.kindOf("budget.xlsx"))
        assertEquals(DocKind.WORD, DocText.kindOf("cv.docx"))
        assertEquals(DocKind.TEXT, DocText.kindOf("notes.txt"))
        assertNull(DocText.kindOf("photo.jpg"))
        assertNull(DocText.kindOf("README"))
        assertEquals("application/pdf", DocText.mimeOf("a.pdf"))
    }

    // Test: The words of a .docx body are read with paragraph breaks.
    @Test fun readsDocx() {
        val xml = """<w:document><w:body><w:p><w:r><w:t>Offer Letter</w:t></w:r></w:p><w:p><w:r><w:t>Salary &amp; CTC</w:t></w:r></w:p></w:body></w:document>"""
        val bytes = zip("[Content_Types].xml" to "<Types/>", "word/document.xml" to xml)
        assertEquals("Offer Letter\nSalary & CTC", DocText.readZipOffice("offer.docx", ByteArrayInputStream(bytes)))
    }

    // Test: An .xlsx gives its shared strings and sheet names, not its numbers.
    @Test fun readsXlsxStringsAndSheetNames() {
        val wb = """<workbook><sheets><sheet name="Expenses 2026" sheetId="1" r:id="rId1"/></sheets></workbook>"""
        val ss = """<sst><si><t>Opening balance</t></si><si><t>Rent</t></si></sst>"""
        val bytes = zip("xl/workbook.xml" to wb, "xl/sharedStrings.xml" to ss, "xl/worksheets/sheet1.xml" to "<c><v>4500</v></c>")
        val text = DocText.readZipOffice("money.xlsx", ByteArrayInputStream(bytes))
        assertTrue(text, text.contains("Expenses 2026"))
        assertTrue(text, text.contains("Opening balance"))
        assertFalse(text, text.contains("4500"))
    }

    // Test: Slides of a .pptx and the body of an .odt are read.
    @Test fun readsPptxAndOdt() {
        val pptx = zip("ppt/slides/slide1.xml" to "<p:sld><a:p><a:r><a:t>Chapter 3 lecture</a:t></a:r></a:p></p:sld>")
        assertEquals("Chapter 3 lecture", DocText.readZipOffice("c.pptx", ByteArrayInputStream(pptx)))
        val odt = zip("content.xml" to "<office:text><text:p>Rent agreement</text:p></office:text>")
        assertEquals("Rent agreement", DocText.readZipOffice("r.odt", ByteArrayInputStream(odt)))
    }

    // Test: Plain text is cut at MAX_TEXT characters.
    @Test fun plainTextIsCapped() {
        val long = "word ".repeat(5000)
        assertTrue(DocText.readPlain(ByteArrayInputStream(long.toByteArray())).length <= DocText.MAX_TEXT)
    }

    // Test: A bank statement's text puts it in Finance.
    @Test fun financeFromText() {
        val t = "HDFC Bank Statement of Account\nAccount Number 50100\nIFSC HDFC0001\nOpening Balance 10,000 Closing Balance 12,000"
        assertEquals(DocCategory.FINANCE, cats("Acct_Statement.pdf", "Download", t).first())
    }

    // Test: A file name alone (salary slip) is enough for Finance.
    @Test fun salarySlipFromNameOnly() {
        assertEquals(listOf(DocCategory.FINANCE), cats("salary_slip_nov_2026.pdf"))
    }

    // Test: An electricity bill goes to Bills, not Finance.
    @Test fun billIsNotFinance() {
        val t = "Kerala State Electricity Board\nKSEB Bill\nConsumer Number 1155\nUnits consumed 210\nAmount payable Rs 1,340\nDue date 20/12/2026"
        assertEquals(DocCategory.BILLS, cats("bill.pdf", "", t).first())
    }

    // Test: Form 16 goes to Tax.
    @Test fun taxForm16() {
        val t = "FORM NO. 16\nCertificate under section 203 of the Income-tax Act for tax deducted at source on salary\nAssessment Year 2026-27"
        assertEquals(DocCategory.TAX, cats("Form16.pdf", "", t).first())
    }

    // Test: A policy schedule goes to Insurance.
    @Test fun insurancePolicy() {
        val t = "Policy Schedule\nPolicy Number 123456\nSum Insured 5,00,000\nPremium 12,400\nNominee: Anu"
        assertEquals(DocCategory.INSURANCE, cats("policy.pdf", "", t).first())
    }

    // Test: A mark sheet goes to Education.
    @Test fun educationMarkSheet() {
        val t = "University of Kerala\nGrade Card\nSemester 4 examination\nRegister Number 2210\nSGPA 8.2"
        assertEquals(DocCategory.EDUCATION, cats("result.pdf", "", t).first())
    }

    // Test: A resume goes to Work.
    @Test fun workResume() {
        val t = "Curriculum Vitae\nWork Experience\nSoftware engineer, 2021 - now\nSkills: Kotlin, Android"
        assertEquals(DocCategory.WORK, cats("profile.docx", "Documents", t).first())
    }

    // Test: A lab report goes to Medical (locked).
    @Test fun medicalReport() {
        val t = "City Hospital Laboratory\nPatient Name: Ravi\nHaemoglobin 13.2 g/dL Reference range 13-17\nBlood test report"
        assertEquals(DocCategory.MEDICAL, cats("report.pdf", "", t).first())
    }

    // Test: An Aadhaar card goes to ID and no other category.
    @Test fun aadhaarIsIdAlone() {
        val t = "Unique Identification Authority of India\nGovernment of India\nAadhaar\nDOB: 01/01/1990"
        assertEquals(listOf(DocCategory.ID), cats("scan.pdf", "", t))
    }

    // Test: A bank statement that mentions a PAN stays in Finance, not ID.
    @Test fun bankStatementMentioningPanIsNotId() {
        val t = "Statement of Account\nAccount Number 1234\nIFSC SBIN0001\nOpening balance 100\nClosing balance 50\nDate of birth on record\nPAN card linked"
        assertEquals(DocCategory.FINANCE, cats("statement.pdf", "", t).first())
        assertFalse(cats("statement.pdf", "", t).contains(DocCategory.ID))
    }

    // Test: A rent agreement goes to Legal.
    @Test fun legalRentAgreement() {
        val t = "RENTAL AGREEMENT\nThis agreement is made between the Landlord and the Tenant, hereinafter called the Lessee"
        assertEquals(DocCategory.LEGAL, cats("agreement.pdf", "", t).first())
    }

    // Test: A train e-ticket goes to Travel.
    @Test fun travelTicket() {
        val t = "IRCTC Electronic Reservation Slip\nPNR 4521\nTrain No 16301\nCoach S4 Berth 32\nPassenger details"
        assertEquals(DocCategory.TRAVEL, cats("ticket.pdf", "", t).first())
    }

    // Test: A user manual goes to Manuals.
    @Test fun manual() {
        val t = "User Manual\nSafety instructions\nTroubleshooting\nWarranty"
        assertEquals(DocCategory.MANUALS, cats("washer.pdf", "", t).first())
    }

    // Test: A file that matches no words goes to Other.
    @Test fun nothingMatchesIsOther() {
        assertEquals(listOf(DocCategory.OTHER), cats("IMG_0001.pdf", "Download", ""))
        assertEquals(listOf(DocCategory.OTHER), cats("draft.txt", "", "hello there, see you tomorrow"))
    }

    // Test: Keywords match whole words only, not parts of longer words.
    @Test fun wholeWordsOnly() {
        // "billion" and "taxi" must not count as bill or tax.
        assertEquals(listOf(DocCategory.OTHER), cats("x.txt", "", "a billion stars seen from a taxi"))
    }

    // Test: "Why this category?" names the category and the words that matched.
    @Test fun explainNamesWords() {
        val r = DocClassifier.classify("salary_slip.pdf", "", "Net pay 40,000")
        assertTrue(r.explain(), r.explain().startsWith("Finance: "))
        assertTrue(r.explain(), r.explain().contains("net pay"))
    }

    // Test: The storage walk skips hidden folders and Android/data but keeps WhatsApp documents in Android/media.
    @Test fun finderSkipsHiddenAndAppData() {
        val root = kotlin.io.path.createTempDirectory("docs").toFile()
        fun put(rel: String) = java.io.File(root, rel).apply { parentFile!!.mkdirs(); writeText("x") }
        put("Download/Bank/statement.pdf")
        put("Documents/cv.docx")
        put("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/bill.pdf")
        put("Android/data/com.other/files/secret.pdf")
        put(".hidden/a.pdf")
        put("DCIM/Camera/photo.jpg")
        val found = DocFinder.find(root).map { it.folder + "/" + it.name }.sorted()
        assertEquals(
            listOf("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/bill.pdf", "Documents/cv.docx", "Download/Bank/statement.pdf"),
            found,
        )
        root.deleteRecursively()
    }
}
