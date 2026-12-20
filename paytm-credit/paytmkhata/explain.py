"""The offer, explained in plain English, Hindi or Kannada."""

from __future__ import annotations

TEXT = {
    "en": {
        "ok": "Your shop should take in enough by {due} to pay {supplier} ₹{bill} yourself. You don't need credit for this bill.",
        "offer": "By {pay_on} your shop can likely set aside ₹{own} of the ₹{bill} bill. We can pay {supplier} the other ₹{credit} on {pay_on}. You repay ₹{inst} a day for {tenure} days, ₹{total} in all (fee ₹{fee}).",
        "decline_all": "We can't offer credit for this bill yet, because recent sales are too uneven to repay it on time.",
        "decline": "This bill is too large for your recent sales. We can cover up to ₹{max_amount} of it; the rest stays with you.",
        "msme": "{supplier} is a micro or small enterprise. Paying by {msme_by} avoids MSMED interest and keeps this purchase deductible this year (Section 43B(h)).",
    },
    "hi": {
        "ok": "{due} तक आपकी दुकान में इतनी बिक्री होनी चाहिए कि आप {supplier} का ₹{bill} का बिल खुद चुका सकें। इस बिल के लिए लोन की ज़रूरत नहीं है।",
        "offer": "{pay_on} तक आप ₹{bill} के बिल में से लगभग ₹{own} खुद जमा कर सकते हैं। बाकी ₹{credit} हम {pay_on} को {supplier} को चुका सकते हैं। आप {tenure} दिन तक रोज़ ₹{inst} लौटाएँगे, कुल ₹{total} (फ़ीस ₹{fee})।",
        "decline_all": "अभी इस बिल के लिए लोन नहीं मिल सकता, क्योंकि हाल की बिक्री इतनी स्थिर नहीं है कि समय पर चुकाया जा सके।",
        "decline": "हाल की बिक्री के हिसाब से यह बिल बड़ा है। हम इसमें से ₹{max_amount} तक दे सकते हैं, बाकी आपको देना होगा।",
        "msme": "{supplier} एक सूक्ष्म या लघु उद्यम है। {msme_by} तक भुगतान करने पर MSMED ब्याज नहीं लगेगा और यह खरीद इसी साल के खर्च में गिनी जाएगी (धारा 43B(h))।",
    },
    "kn": {
        "ok": "{due} ರೊಳಗೆ ನಿಮ್ಮ ಅಂಗಡಿಯಲ್ಲಿ ಸಾಕಷ್ಟು ವ್ಯಾಪಾರ ಆಗುವ ಸಾಧ್ಯತೆ ಇದೆ, ಆದ್ದರಿಂದ {supplier} ಅವರ ₹{bill} ಬಿಲ್ ಅನ್ನು ನೀವೇ ಪಾವತಿಸಬಹುದು. ಈ ಬಿಲ್‌ಗೆ ಸಾಲ ಬೇಕಿಲ್ಲ.",
        "offer": "{pay_on} ರೊಳಗೆ ₹{bill} ಬಿಲ್‌ನಲ್ಲಿ ಸುಮಾರು ₹{own} ಅನ್ನು ನೀವೇ ಉಳಿಸಬಹುದು. ಉಳಿದ ₹{credit} ಅನ್ನು ನಾವು {pay_on} ರಂದು {supplier} ಅವರಿಗೆ ಪಾವತಿಸಬಹುದು. ನೀವು {tenure} ದಿನಗಳ ಕಾಲ ದಿನಕ್ಕೆ ₹{inst} ಮರುಪಾವತಿಸುತ್ತೀರಿ, ಒಟ್ಟು ₹{total} (ಶುಲ್ಕ ₹{fee}).",
        "decline_all": "ಇತ್ತೀಚಿನ ವ್ಯಾಪಾರ ಏರಿಳಿತದಿಂದಾಗಿ ಈ ಬಿಲ್‌ಗೆ ಈಗ ಸಾಲ ನೀಡಲು ಆಗುವುದಿಲ್ಲ.",
        "decline": "ಇತ್ತೀಚಿನ ವ್ಯಾಪಾರಕ್ಕೆ ಹೋಲಿಸಿದರೆ ಈ ಬಿಲ್ ದೊಡ್ಡದು. ನಾವು ಇದರಲ್ಲಿ ₹{max_amount} ವರೆಗೆ ಪಾವತಿಸಬಹುದು, ಉಳಿದದ್ದು ನಿಮ್ಮದು.",
        "msme": "{supplier} ಒಂದು ಸೂಕ್ಷ್ಮ ಅಥವಾ ಸಣ್ಣ ಉದ್ಯಮ. {msme_by} ರೊಳಗೆ ಪಾವತಿಸಿದರೆ MSMED ಬಡ್ಡಿ ತಪ್ಪುತ್ತದೆ ಮತ್ತು ಈ ಖರೀದಿ ಈ ವರ್ಷದ ಖರ್ಚಿನಲ್ಲಿ ಸೇರುತ್ತದೆ (ಸೆಕ್ಷನ್ 43B(h)).",
    },
}

LANGS = tuple(TEXT)


def inr(x: float) -> str:
    """Indian digit grouping: 1234567 -> 12,34,567."""
    s = f"{round(x):d}"
    if len(s) <= 3:
        return s
    head, tail = s[:-3], s[-3:]
    groups = []
    while len(head) > 2:
        groups.insert(0, head[-2:])
        head = head[:-2]
    if head:
        groups.insert(0, head)
    return ",".join(groups + [tail])


def explain(decision: dict, lang: str = "en") -> list[str]:
    t = TEXT.get(lang, TEXT["en"])
    f = {k: (inr(v) if isinstance(v, (int, float)) and k not in ("tenure",) else v)
         for k, v in decision["values"].items()}
    lines = [t[decision["kind"]].format(**f)]
    if decision["values"].get("msme_by"):
        lines.append(t["msme"].format(**f))
    return lines
