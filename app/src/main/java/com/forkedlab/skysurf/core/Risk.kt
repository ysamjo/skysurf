package com.forkedlab.skysurf.core

/**
 * Buttons the app never presses on the model's word alone. This check runs on the phone, so a web page can't talk its way past it.
 * It goes by the button's label, the app it is in, and the field being typed into; labels in other languages still fall through.
 */
object Risk {
    enum class Kind(val question: String) {
        SEND("Senden?"), PAY("Das kostet Geld. Weitermachen?"), DELETE("Das löscht etwas. Weitermachen?"),
        CALL("Anruf starten?"), SHARE("Das gibt Zugriff auf etwas. Weitermachen?"),
        SENSITIVE("In ein Passwort-, Code- oder Zahlungsfeld tippen?")
    }

    private val words = listOf(
        Kind.PAY to "buy|pay|purchase|order now|place order|checkout|subscribe|donate",
        Kind.DELETE to "delete|remove|erase|uninstall|reset|clear all|format",
        Kind.CALL to "call|video call|voice call",
        Kind.SHARE to "share|allow|grant|install|authorize|accept|upload",
        Kind.SEND to "send|send message|reply|post|publish|tweet|submit",
    ).map { (k, w) -> k to Regex("^(?:$w)(?: .*)?$") }

    private val financeApps = Regex("(^|\\.)(bank(ing)?|paypal|revolut|n26|wise|klarna|sparkasse|commerzbank|deutschebank|db\\.pbc|barclays|chase|citi|americanexpress|payment|wallet|finance)(\\.|$)", RegexOption.IGNORE_CASE)
    private val messengerApps = Regex("whatsapp|telegram|signal|messenger|sms|mms|messages|slack|discord", RegexOption.IGNORE_CASE)
    private val financeActions = Regex("^(?:continue|confirm|next|transfer|withdraw|deposit|approve|authorize|log in|login|sign in|open account|add money|send money|pay|buy)(?: .*)?$")
    private val sensitiveWords = Regex("password|passcode|passwort|\\bpin\\b|otp|one[- ]time|verification code|2fa|two[- ]factor|token|secret|cvv|cvc|card number|iban|account number", RegexOption.IGNORE_CASE)

    fun of(e: El?, app: String = ""): Kind? {
        if (e == null || e.editable) return null
        val t = Screen.norm(e.text)
        if (t.isEmpty()) return if (Regex("(^|_)send($|_)").containsMatchIn(e.viewId.lowercase())) Kind.SEND else null
        // Long text is content (a headline, a chat line), not a button label.
        if (t.split(' ').size > 5) return null
        if (e.clickable && financeApps.containsMatchIn(app.lowercase()) && financeActions.matches(t)) return Kind.PAY
        if (e.clickable && messengerApps.containsMatchIn(app.lowercase()) && Regex("^(?:send|reply|post|share)(?: .*)?$").matches(t)) return Kind.SEND
        return words.firstOrNull { it.second.matches(t) }?.first
    }

    /** A field that asks for a password, OTP, PIN or payment data gets the person's yes before typing. */
    fun sensitive(viewId: String?, hint: String?, text: String?, password: Boolean): Boolean {
        if (password) return true
        val s = listOf(viewId.orEmpty(), hint.orEmpty(), text.orEmpty()).joinToString(" ")
        return sensitiveWords.containsMatchIn(s)
    }

    /** "Send it" said by the person is already the yes for a send button. Money and deleting always get asked again. */
    fun alreadyApproved(kind: Kind, lastWords: String): Boolean {
        val t = Screen.norm(lastWords)
        return kind == Kind.SEND && Regex("^(?:ok |okay |yes |now |ja |bitte )*(?:send|reply|post|sende|schick)(?: it| this| that| now| the message| es| das| die nachricht)*(?: please| bitte)?$").matches(t)
    }
}
