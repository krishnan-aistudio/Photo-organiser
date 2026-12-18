/*
  FILE OVERVIEW
  Smart Categories: words in Indian languages other than Malayalam (which lives with the English
  terms in SmartClassifier) for the categories where text matters most: News, Bills, Tickets,
  ID & Personal Documents, Medical and wishes forwards. Hindi and Marathi (Devanagari), Tamil,
  Telugu, Kannada, Bengali and Assamese, Gujarati, Punjabi (Gurmukhi), Odia and Urdu.

  A word starting with "w:" must stand alone (Hindi "बिल" is a bill, not the start of "बिल्डिंग");
  the others also match inside longer words, which suits Tamil, Telugu and Kannada, whose endings
  join onto the word. Words that also mean everyday things (Hindi "आधार" is also "basis") get low
  weights, so they only add to stronger evidence such as an Aadhaar number.
*/

package com.promptphotos.app.smartcat

import com.promptphotos.app.smartcat.SmartCatalog.BILLS
import com.promptphotos.app.smartcat.SmartCatalog.FORWARDS
import com.promptphotos.app.smartcat.SmartCatalog.MEDICAL
import com.promptphotos.app.smartcat.SmartCatalog.NEWS
import com.promptphotos.app.smartcat.SmartCatalog.PERSONAL
import com.promptphotos.app.smartcat.SmartCatalog.TICKETS

/** Indian-language words by category key, each group with one weight. */
object IndicTerms {
    /** One ordinary word (same as the English rules). */
    private const val W = 0.45f
    /** A strong phrase. */
    private const val S = 0.8f
    /** A supporting word that needs other evidence. */
    private const val L = 0.3f
    /** Medical words (the English rules use 0.35 too). */
    private const val M = 0.35f

    /**
     * Category key → (weight, words) groups. A key like "news.breaking" is a sub-category
     * (the part after the dot). SmartClassifier adds these to its text rules.
     */
    val GROUPS: List<Triple<String, Float, List<String>>> = listOf(
        // ---- News: "news", "breaking news" and the like
        Triple(NEWS, W, listOf(
            "w:समाचार", "w:खबर", "w:खबरें", "w:न्यूज", "w:बातमी", "w:बातम्या",
            "செய்தி", "நியூஸ்", "వార్త", "న్యూస్", "ಸುದ್ದಿ", "ನ್ಯೂಸ್",
            "w:খবর", "w:সংবাদ", "w:নিউজ", "w:বাতৰি", "w:સમાચાર", "w:ન્યૂઝ",
            "w:ਖਬਰ", "w:ਖਬਰਾਂ", "w:ਨਿਊਜ", "w:ଖବର", "w:ସମ୍ବାଦ", "w:ନ୍ୟୁଜ୍", "w:خبر", "w:خبریں", "w:نیوز",
        )),
        Triple(NEWS, S, listOf(
            "ब्रेकिंग न्यूज", "ताजा खबर", "बड़ी खबर", "ताज्या बातम्या", "பிரேக்கிங் நியூஸ்", "முக்கிய செய்தி",
            "బ్రేకింగ్ న్యూస్", "ಬ್ರೇಕಿಂಗ್ ನ್ಯೂಸ್", "ব্রেকিং নিউজ", "બ્રેકિંગ ન્યૂઝ", "ਬ੍ਰੇਕਿੰਗ ਨਿਊਜ", "ବ୍ରେକିଂ ନ୍ୟୁଜ୍", "بریکنگ نیوز",
        )),
        Triple("$NEWS.breaking", S, listOf(
            "ब्रेकिंग", "பிரேக்கிங்", "బ్రేకింగ్", "ಬ್ರೇಕಿಂಗ್", "ব্রেকিং", "બ્રેકિંગ", "ਬ੍ਰੇਕਿੰਗ", "ବ୍ରେକିଂ", "بریکنگ",
        )),

        // ---- Bills: "bill", "electricity bill", "amount due"
        Triple(BILLS, W, listOf(
            "w:बिल", "w:बीजक", "w:பில்", "w:బిల్లు", "w:ಬಿಲ್", "w:বিল", "w:બિલ", "w:ਬਿੱਲ", "w:ବିଲ୍",
        )),
        Triple(BILLS, S, listOf(
            "बिजली बिल", "वीज बिल", "देय राशि", "மின் கட்டணம்", "విద్యుత్ బిల్లు", "ವಿದ್ಯುತ್ ಬಿಲ್", "বিদ্যুৎ বিল",
            "વીજળી બિલ", "ਬਿਜਲੀ ਬਿੱਲ", "ବିଦ୍ୟୁତ ବିଲ୍", "بجلی کا بل",
        )),
        Triple("$BILLS.electricity", S, listOf(
            "बिजली बिल", "वीज बिल", "மின் கட்டணம்", "విద్యుత్ బిల్లు", "ವಿದ್ಯುತ್ ಬಿಲ್", "বিদ্যুৎ বিল", "વીજળી બિલ",
            "ਬਿਜਲੀ ਬਿੱਲ", "ବିଦ୍ୟୁତ ବିଲ୍", "بجلی کا بل",
        )),

        // ---- Tickets: "ticket", "train", "bus"
        Triple(TICKETS, W, listOf(
            "w:टिकट", "w:तिकीट", "டிக்கெட்", "டிக்கட்", "టికెట్", "ಟಿಕೆಟ್", "w:টিকিট", "w:ટિકિટ", "w:ਟਿਕਟ", "w:ଟିକେଟ୍", "w:ٹکٹ",
        )),
        Triple(TICKETS, S, listOf("रेल टिकट", "बस टिकट", "பயணச்சீட்டு", "ரயில் டிக்கெட்", "రైలు టికెట్", "ಬಸ್ ಟಿಕೆಟ್", "ট্রেনের টিকিট")),
        Triple("$TICKETS.trains", L, listOf(
            "w:रेलवे", "w:ट्रेन", "ரயில்", "రైలు", "ರೈಲು", "w:ট্রেন", "w:ટ્રેન", "w:ਰੇਲ", "w:ଟ୍ରେନ୍",
        )),
        Triple("$TICKETS.buses", L, listOf(
            "w:बस", "பேருந்து", "w:బస్సు", "w:ಬಸ್", "w:বাস", "w:બસ", "w:ਬੱਸ", "w:ବସ୍",
        )),

        // ---- ID & Personal Documents: "Aadhaar", "Government of India" (low: these words alone aren't an ID)
        Triple(PERSONAL, L, listOf(
            "w:आधार", "ஆதார்", "ఆధార్", "ಆಧಾರ್", "w:আধার", "w:આધાર", "w:ਆਧਾਰ", "w:ଆଧାର", "w:آدھار",
            "भारत सरकार", "இந்திய அரசு", "భారత ప్రభుత్వం", "ಭಾರತ ಸರ್ಕಾರ", "ভারত সরকার", "ભારત સરકાર", "ਭਾਰਤ ਸਰਕਾਰ", "ଭାରତ ସରକାର",
            "जन्म तिथि",
        )),
        Triple("$PERSONAL.aadhaar", L, listOf(
            "w:आधार", "ஆதார்", "ఆధార్", "ಆಧಾರ್", "w:আধার", "w:આધાર", "w:ਆਧਾਰ", "w:ଆଧାର", "w:آدھار",
        )),
        // Printed on every Aadhaar card: "Unique Identification Authority of India", "my Aadhaar, my identity".
        Triple(PERSONAL, S, listOf("भारतीय विशिष्ट पहचान प्राधिकरण", "मेरा आधार मेरी पहचान")),
        Triple("$PERSONAL.aadhaar", S, listOf("भारतीय विशिष्ट पहचान प्राधिकरण", "मेरा आधार मेरी पहचान")),

        // ---- Medical: "hospital", "doctor", "patient", "medicine"
        Triple(MEDICAL, M, listOf(
            "w:अस्पताल", "w:रुग्णालय", "w:डॉक्टर", "w:मरीज", "w:दवा", "w:दवाई",
            "மருத்துவமனை", "மருத்துவர்", "நோயாளி", "மருந்து", "ఆసుపత్రి", "వైద్యుడు", "రోగి", "మందులు",
            "ಆಸ್ಪತ್ರೆ", "ವೈದ್ಯರು", "ರೋಗಿ", "ಔಷಧ", "w:হাসপাতাল", "w:ডাক্তার", "w:রোগী", "w:ওষুধ",
            "w:હોસ્પિટલ", "w:ડૉક્ટર", "w:દર્દી", "w:દવા", "w:ਹਸਪਤਾਲ", "w:ਡਾਕਟਰ", "w:ਮਰੀਜ", "w:ਦਵਾਈ",
            "w:ହସ୍ପିଟାଲ", "w:ଡାକ୍ତର", "w:ରୋଗୀ", "w:ଔଷଧ", "w:ہسپتال", "w:ڈاکٹر", "w:مریض", "w:دوا",
        )),

        // ---- Wishes forwards: "good morning", "good night"
        Triple("$FORWARDS.wishes", S, listOf(
            "w:सुप्रभात", "शुभ रात्रि", "शुभ प्रभात", "शुभ सकाळ", "காலை வணக்கம்", "இனிய இரவு", "శుభోదయం", "శుభరాత్రి",
            "ಶುಭೋದಯ", "ಶುಭ ರಾತ್ರಿ", "w:সুপ্রভাত", "শুভ রাত্রি", "w:સુપ્રભાત", "શુભ રાત્રિ", "ਸ਼ੁਭ ਸਵੇਰ", "ਸ਼ੁਭ ਰਾਤ",
            "ଶୁଭ ସକାଳ", "ଶୁଭ ରାତ୍ରି", "صبح بخیر", "شب بخیر",
        )),
    )
}
