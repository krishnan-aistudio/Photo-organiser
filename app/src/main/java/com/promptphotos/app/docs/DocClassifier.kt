/*
  FILE OVERVIEW
  Document Organiser categories and the keyword rules that sort a document into them, on the device.
  A file is scored from its text, its file name and its folder; words in the name or folder count
  double. ID wins alone (a file in ID shows in no other category), and needs strong ID words.
  Pure Kotlin, unit tested in DocClassifierTest. Bump VERSION when the rules change.
*/

package com.promptphotos.app.docs

/** A document category: key saved in the database, short title, locked behind fingerprint or not. */
enum class DocCategory(val key: String, val title: String, val locked: Boolean = false) {
    FINANCE("finance", "Finance"),
    BILLS("bills", "Bills"),
    TAX("tax", "Tax"),
    INSURANCE("insurance", "Insurance"),
    EDUCATION("education", "Education"),
    WORK("work", "Work"),
    MEDICAL("medical", "Medical", locked = true),
    ID("id", "ID", locked = true),
    LEGAL("legal", "Legal"),
    TRAVEL("travel", "Travel"),
    MANUALS("manuals", "Manuals"),
    OTHER("other", "Other");

    companion object {
        /** Look-up from a saved key. */
        fun of(key: String?): DocCategory? = entries.firstOrNull { it.key == key }
    }
}

/** Categories for one file and the words that put it there (shown under "Why this category?"). */
data class DocResult(val categories: List<DocCategory>, val reasons: Map<DocCategory, List<String>>) {
    /** One line per category: "Finance: bank statement, account number". */
    fun explain(): String =
        categories.joinToString("\n") { c ->
            val words = reasons[c].orEmpty()
            if (words.isEmpty()) "${c.title}: no matching words" else "${c.title}: ${words.joinToString(", ")}"
        }
}

/** Keyword scoring that puts a document in one or two categories (or ID alone, or Other). */
object DocClassifier {
    /** Bump when rules change: every document is sorted again (its text is not read again). */
    const val VERSION = 1
    /** Score a category needs. */
    private const val MIN_SCORE = 3
    /** Score ID needs (ID words show up in many bank and tax papers). */
    private const val ID_MIN_SCORE = 6
    /** Most categories per file. */
    private const val MAX_CATEGORIES = 2

    /** Keyword (normalised, whole words) to weight, per category. */
    private val RULES: Map<DocCategory, Map<String, Int>> = mapOf(
        DocCategory.FINANCE to mapOf(
            "bank statement" to 4, "account statement" to 4, "statement of account" to 4, "salary slip" to 4, "payslip" to 4,
            "pay slip" to 4, "salary" to 2, "net pay" to 3, "gross salary" to 3, "account number" to 2, "ifsc" to 3,
            "opening balance" to 3, "closing balance" to 3, "available balance" to 2, "transaction" to 1, "transactions" to 1,
            "debit" to 1, "credit" to 1, "withdrawal" to 2, "deposit" to 2, "loan" to 2, "emi" to 2, "interest rate" to 2,
            "mutual fund" to 4, "sip" to 1, "nav" to 1, "folio" to 3, "demat" to 4, "portfolio" to 2, "dividend" to 2,
            "fixed deposit" to 4, "passbook" to 4, "credit card statement" to 4, "upi" to 1, "neft" to 2, "rtgs" to 2,
            "imps" to 2, "cheque" to 2, "budget" to 2, "expenses" to 2, "expense" to 1, "bank" to 1,
        ),
        DocCategory.BILLS to mapOf(
            "invoice" to 3, "tax invoice" to 4, "bill" to 2, "bill no" to 3, "bill number" to 3, "bill date" to 3,
            "due date" to 2, "amount due" to 3, "amount payable" to 3, "total amount" to 2, "receipt" to 3,
            "payment receipt" to 4, "electricity" to 3, "kseb" to 4, "consumer number" to 3, "units consumed" to 4,
            "water charges" to 3, "gas bill" to 4, "broadband" to 2, "postpaid" to 3, "recharge" to 2, "order id" to 2,
            "order summary" to 3, "subtotal" to 2, "sub total" to 2, "grand total" to 3, "cgst" to 2, "sgst" to 2,
            "hsn" to 2, "qty" to 1, "quantity" to 1, "paid" to 1,
        ),
        DocCategory.TAX to mapOf(
            "income tax" to 3, "income tax return" to 4, "itr" to 3, "form 16" to 5, "form 16a" to 5, "form 26as" to 5,
            "tds" to 3, "tds certificate" to 5, "assessment year" to 4, "acknowledgement number" to 2, "taxable income" to 4,
            "tax deducted" to 3, "gstr" to 4, "gst return" to 4, "gstin" to 2, "tax computation" to 4, "deductions" to 1,
            "section 80c" to 4, "80c" to 3, "refund" to 1, "efiling" to 3, "e filing" to 3,
        ),
        DocCategory.INSURANCE to mapOf(
            "insurance" to 3, "policy number" to 4, "policy no" to 4, "policy schedule" to 4, "premium" to 3,
            "sum assured" to 4, "sum insured" to 4, "insured" to 2, "nominee" to 2, "policyholder" to 4, "policy holder" to 4,
            "claim" to 2, "claim form" to 4, "lic" to 3, "life insurance" to 4, "health insurance" to 4, "motor insurance" to 4,
            "third party" to 2, "renewal" to 1, "endorsement" to 2, "no claim bonus" to 4,
        ),
        DocCategory.EDUCATION to mapOf(
            "mark sheet" to 4, "marksheet" to 4, "marks" to 2, "grade" to 1, "grade card" to 4, "cgpa" to 4, "sgpa" to 4,
            "semester" to 3, "certificate" to 1, "degree" to 2, "diploma" to 2, "university" to 3, "college" to 2,
            "school" to 2, "student" to 2, "roll no" to 3, "roll number" to 3, "register number" to 2, "examination" to 3,
            "exam" to 2, "question paper" to 4, "syllabus" to 4, "assignment" to 2, "lecture" to 2, "chapter" to 2,
            "notes" to 1, "course" to 2, "admission" to 2, "hall ticket" to 4, "admit card" to 4, "transcript" to 3,
            "cbse" to 4, "icse" to 4, "board of" to 1, "tuition" to 2, "homework" to 3, "worksheet" to 3, "exercise" to 1,
        ),
        DocCategory.WORK to mapOf(
            "resume" to 4, "curriculum vitae" to 4, "cv" to 2, "work experience" to 3, "professional experience" to 3,
            "skills" to 1, "offer letter" to 5, "appointment letter" to 5, "relieving letter" to 5, "experience letter" to 5,
            "employee" to 2, "employee id" to 3, "employer" to 2, "designation" to 2, "joining date" to 3, "date of joining" to 3,
            "appraisal" to 4, "performance review" to 4, "timesheet" to 4, "meeting minutes" to 4, "minutes of meeting" to 4,
            "project" to 1, "report" to 1, "quarterly" to 1, "proposal" to 2, "agenda" to 2, "hr" to 1, "ctc" to 3,
        ),
        DocCategory.MEDICAL to mapOf(
            "patient" to 3, "patient name" to 4, "hospital" to 3, "clinic" to 2, "doctor" to 2, "dr" to 1, "diagnosis" to 4,
            "prescription" to 4, "rx" to 2, "tablet" to 2, "tab" to 1, "capsule" to 2, "dosage" to 3, "lab report" to 4,
            "laboratory" to 3, "pathology" to 4, "blood test" to 4, "haemoglobin" to 4, "hemoglobin" to 4, "glucose" to 3,
            "cholesterol" to 3, "thyroid" to 3, "discharge summary" to 5, "radiology" to 4, "x ray" to 3, "mri" to 3,
            "ct scan" to 4, "ultrasound" to 4, "scan report" to 3, "vaccination" to 3, "vaccine" to 3, "medical" to 2,
            "reference range" to 4, "specimen" to 3, "opd" to 3, "consultation" to 2, "pharmacy" to 3,
        ),
        DocCategory.ID to mapOf(
            "aadhaar" to 4, "aadhar" to 4, "unique identification authority" to 5, "uidai" to 5, "enrolment no" to 2,
            "permanent account number" to 5, "pan card" to 4, "passport" to 3, "republic of india" to 2,
            "driving licence" to 5, "driving license" to 5, "election commission" to 3, "elector" to 3, "voter id" to 5,
            "epic no" to 3, "date of birth" to 1, "dob" to 1, "government of india" to 1, "identity card" to 4, "id card" to 4,
            "ration card" to 5, "birth certificate" to 5,
        ),
        DocCategory.LEGAL to mapOf(
            "agreement" to 3, "rent agreement" to 5, "rental agreement" to 5, "lease" to 3, "lease deed" to 5, "sale deed" to 5,
            "deed" to 3, "affidavit" to 5, "power of attorney" to 5, "contract" to 2, "terms and conditions" to 1,
            "hereinafter" to 4, "witnesseth" to 5, "witness" to 2, "notary" to 4, "stamp paper" to 5, "court" to 3,
            "petition" to 4, "advocate" to 3, "legal notice" to 5, "tenant" to 3, "landlord" to 3, "lessor" to 4, "lessee" to 4,
            "property" to 1, "registration" to 1, "encumbrance" to 5, "possession certificate" to 5,
        ),
        DocCategory.TRAVEL to mapOf(
            "e ticket" to 4, "eticket" to 4, "ticket" to 2, "boarding pass" to 5, "pnr" to 4, "flight" to 3, "airline" to 3,
            "departure" to 2, "arrival" to 2, "itinerary" to 4, "booking id" to 3, "booking confirmation" to 4, "irctc" to 5,
            "train no" to 4, "coach" to 2, "berth" to 4, "seat no" to 2, "hotel" to 2, "check in" to 2, "check out" to 1,
            "visa" to 3, "bus ticket" to 5, "journey" to 2, "passenger" to 3, "travel" to 2, "trip" to 1,
        ),
        DocCategory.MANUALS to mapOf(
            "user manual" to 5, "user guide" to 5, "instruction manual" to 5, "owner s manual" to 5, "owners manual" to 5,
            "quick start" to 4, "installation" to 3, "troubleshooting" to 4, "warranty" to 4, "warranty card" to 5,
            "specifications" to 3, "safety instructions" to 4, "model no" to 2, "model number" to 2, "serial number" to 2,
            "operating instructions" to 5, "maintenance" to 2, "manual" to 2,
        ),
    )

    /** Lower case, letters and digits only, one space between words, with spaces at both ends. */
    fun normalise(s: String): String =
        " " + s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim() + " "

    /**
     * Categories for a file from its [name], the [folder] it sits in (path relative to storage) and its
     * [text] (may be empty). Never returns an empty list: files that match nothing go to Other.
     */
    fun classify(name: String, folder: String, text: String): DocResult {
        // Name without extension plus folder path are "hints"; the document text is the "body".
        val base = name.substringBeforeLast('.')
        val hints = normalise("$base $folder")
        val body = normalise(text)
        val scores = HashMap<DocCategory, Int>()
        val reasons = HashMap<DocCategory, MutableList<String>>()
        for ((cat, words) in RULES) {
            var score = 0
            for ((word, weight) in words) {
                if (weight <= 0) continue
                // Spaces around the word make it match whole words only ("tab" not inside "table").
                val w = " $word "
                val inHints = hints.contains(w)
                val inBody = body.contains(w)
                if (!inHints && !inBody) continue
                score += if (inHints) weight * 2 else weight // name/folder words count double
                reasons.getOrPut(cat) { ArrayList() } += word
            }
            if (score > 0) scores[cat] = score
        }
        val idScore = scores[DocCategory.ID] ?: 0
        val top = scores.filterKeys { it != DocCategory.ID }.values.maxOrNull() ?: 0
        // ID alone, when its words are strong and nothing else is clearly stronger.
        if (idScore >= ID_MIN_SCORE && idScore * 2 >= top) {
            return DocResult(listOf(DocCategory.ID), mapOf(DocCategory.ID to reasons[DocCategory.ID].orEmpty().take(6)))
        }
        // Otherwise up to two categories that pass MIN_SCORE and are at least half as strong as the best.
        val picked = scores.filterKeys { it != DocCategory.ID }
            .filterValues { it >= MIN_SCORE && it * 2 >= top }
            .entries.sortedByDescending { it.value }.take(MAX_CATEGORIES).map { it.key }
        if (picked.isEmpty()) return DocResult(listOf(DocCategory.OTHER), emptyMap())
        return DocResult(picked, picked.associateWith { reasons[it].orEmpty().take(6) })
    }
}
