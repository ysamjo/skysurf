package com.forkedlab.skysurf.core

/** Things the phone does by itself, without asking Gemini, in the ways people really say them. English and German. */
object Commands {
    /** [open]: longer sentences can start with the same words ("open Chrome and find..."), so wait a little longer for the rest. */
    data class Hit(val act: Act, val open: Boolean = false) {
        /** Ends in words of their own choice, so there is no telling when it is complete. */
        val free get() = open && (act is Act.Url || act is Act.Phone && act.arg.isNotEmpty())
    }

    private class Rule(pattern: String, val open: Boolean = false, val act: (List<String>) -> Act?) { val re = Regex(pattern) }

    private val before = Regex("^(?:nein warte|warte nein|ach nein|nein nein|nein danke|warte|nochmal|nein|nee|eigentlich|entschuldigung|sorry|ich meine|ich möchte|ich will|ich hätte gern|kannst du|könntest du|würdest du|bitte|einfach|äh|ähm|hm|also|ok|okay|hey|so|jetzt|und|no wait|wait no|oh wait|wait|no no|no actually|actually|i mean|or rather|i need to|i want to|i d like to|hmm|please|just|can you|could you|would you|will you|i want you to) ")
    private val after = Regex(" (?:please|now|right now|for me|thanks|thank you|bitte|jetzt|sofort|für mich|danke|danke schön|vielen dank|mal)$")
    /** Lower case, no punctuation, no politeness. */
    fun plain(s: String): String {
        var t = Screen.norm(s)
        while (true) { val n = t.replace(before, "").replace(after, ""); if (n == t) break; t = n }
        return t
    }

    private fun phone(what: String, arg: String = "") = { _: List<String> -> Act.Phone(what, arg) }
    private fun lines(vararg l: String) = { _: List<String> -> Act.Script(l.toList()) }
    private const val N = "(\\d+|[a-zäöüß]+(?: five)?)"

    private val rules = listOf(
        // Sound
        Rule("(?:set |turn |put )?(?:the )?(?:volume|sound) (?:to |at )?(\\d+)(?: percent)?", true) { Act.Phone("VOLUME", it[0]) },
        Rule("(?:set |turn |put )?(?:the )?(?:volume|sound) (?:to |at )?(?:the )?(?:max|maximum|full)|full volume|(?:max|maximum) volume", act = phone("VOLUME", "100")),
        Rule("(?:turn |make )?(?:the )?(?:volume|sound|it|that) (?:up|louder)(?: a (?:little )?bit| a little)?|turn (?:up )?(?:the )?(?:volume|sound)(?: up)|turn up the (?:volume|sound)|volume (?:up|higher)|(?:a (?:little )?bit )?louder|(?:increase|raise) the volume", act = phone("VOLUME", "up")),
        Rule("(?:turn |make )?(?:the )?(?:volume|sound|it|that) (?:down|quieter|lower)(?: a (?:little )?bit| a little)?|turn down the (?:volume|sound)|volume (?:down|lower)|(?:a (?:little )?bit )?quieter|(?:decrease|lower|reduce) the volume", act = phone("VOLUME", "down")),
        Rule("mute(?: the| my)?(?: phone| sound| volume| it| everything)?|silence(?: the| my)? phone|(?:turn on |switch to )?silent mode|turn (?:the )?sound off|turn off the sound|sound off", act = phone("MUTE")),
        Rule("unmute(?: the| my)?(?: phone| sound| it)?|turn (?:the )?sound(?: back)? on|turn on the sound|sound on", act = phone("UNMUTE")),
        Rule("(?:turn on |switch to |set )?(?:vibrate|vibration)(?: mode)?", act = phone("VIBRATE")),
        // Light, screen
        Rule("(?:turn|switch) on (?:the |my )?(?:flash ?light|torch|light)|(?:turn |switch )?(?:the )?(?:flash ?light|torch|light) on", act = phone("FLASHLIGHT", "on")),
        Rule("(?:turn|switch) off (?:the |my )?(?:flash ?light|torch|light)|(?:turn |switch )?(?:the )?(?:flash ?light|torch|light) off", act = phone("FLASHLIGHT", "off")),
        Rule("flash ?light|torch", act = phone("FLASHLIGHT")),
        Rule("(?:(?:take|make|do|grab|capture|get) )?(?:a |the |another )?(?:screenshot|screen shot)(?: of (?:the|this|my) (?:screen|page|phone))?|capture (?:the |this )?screen", act = phone("SCREENSHOT")),
        Rule("lock(?: the| my)?(?: phone| screen)?|turn (?:the )?screen off|turn off (?:the )?screen|go to sleep", act = phone("LOCK")),
        Rule("unlock(?: the| my)?(?: phone| screen)?|wake up|wake(?: up)? (?:the |my )?phone|turn (?:the )?screen on|turn on (?:the )?screen", act = phone("UNLOCK")),
        Rule("(?:open |show )?(?:the )?quick settings", act = phone("QUICKSETTINGS")),
        Rule("(?:set |turn |put )?(?:the )?(?:screen )?brightness (?:to |at )?(\\d+)(?: percent)?", true) { Act.Phone("BRIGHTNESS", it[0]) },
        Rule("(?:make |turn )?(?:the )?(?:screen )?brightness (?:up|higher)|(?:make |turn )(?:the )?(?:screen|display|phone) (?:up|(?:a (?:little )?bit |much )?brighter)(?: a (?:little )?bit| a little)?|(?:a (?:little )?bit )?brighter|(?:increase|raise|turn up) the (?:screen )?brightness", act = phone("BRIGHTNESS", "up")),
        Rule("(?:make |turn )?(?:the )?(?:screen )?brightness (?:down|lower)|(?:make |turn )(?:the )?(?:screen|display|phone) (?:down|(?:a (?:little )?bit |much )?(?:darker|dimmer))(?: a (?:little )?bit| a little)?|(?:a (?:little )?bit )?(?:darker|dimmer)|(?:decrease|lower|reduce|turn down) the (?:screen )?brightness|dim the screen", act = phone("BRIGHTNESS", "down")),
        // Messages
        Rule("(?:is there |do i have |have i got )?(?:anything|something) new(?: for me| on my phone)?|(?:did|has) (?:anyone|anybody|somebody|someone) (?:write|text|message|written|texted|messaged)(?: to)?(?: me)?", act = phone("INBOX")),
        Rule("(?:open|see|look at)(?: my| the| all| new)* notifications", act = phone("INBOX")),
        Rule("(?:check|show|any|do i have|have i got|are there|what are)(?: me)?(?: any| my| the| new| all| unread)*(?: new)? (?:notifications?|messages)|notifications?|what s new|anything new", act = phone("INBOX")),
        Rule("who(?:m)? (?:is|s|are|was)(?: the| this| that| it| last| latest| new)*(?: message| notification| text| one)? from|from who(?:m)?(?: is it| is this)?|who (?:wrote|texted|messaged|is writing)(?: to)?(?: me)?|who sent(?: me)?(?: the| this| that| it)*(?: message| text)?", act = phone("WHO")),
        Rule("read(?: out)?(?: me)?(?: the| this| that| my| last| latest| new)* (?:messages?|notifications?|text|it)(?: to me| out loud| aloud| out)?|what does (?:it|the message|this message|he|she) say|what (?:did|does|do) (?:he|she|they) (?:write|say|want)|what(?: is| s) in the message", act = phone("READ")),
        Rule("(?:read )?(?:the )?next (?:message|notification)", act = phone("NEXT")),
        Rule("(?:let s |let us |let me |i want to |i d like to |i would like to )?(?:reply|answer|respond|write back|text back)(?: to| the| this| that| it| him| her| them| message| back| me| last| text)*", true, phone("REPLY")),
        // Mail
        Rule("(?:check|open|read|show|see)(?: me)?(?: my| the| new| latest| unread)* (?:e ?mails?|gmail|g mail|mail|mailbox|inbox)|(?:any|do i have(?: any)?)(?: new)? (?:e ?mails?|mail)", act = phone("MAILBOX")),
        Rule("(?:write|compose|create|start|send|new)(?: me| a| an| new)* (?:e ?mail|mail)", true, phone("MAIL")),
        // Time
        Rule("what time is it|what s the time|(?:tell me )?the time", act = phone("TIME")),
        Rule("what s the date|what(?: s the)? day is (?:it|today)(?: today)?|what s today s date|what date is (?:it|today)", act = phone("DATE")),
        Rule("battery(?: level| status)?|(?:how much|what s(?: my| the)?|check(?: my| the)?|show(?: my| the)?) battery(?: level| left| is left| do i have(?: left)?)*", act = phone("BATTERY")),
        Rule("(?:set |start |put )?(?:a |the |me )*timer (?:for |to |on )?$N (second|minute|hour)s?", true) { timer(it[0], it[1]) },
        Rule("(?:set |start |give me )?(?:a |an )?$N (second|minute|hour)s?(?: timer)", true) { timer(it[0], it[1]) },
        Rule("(?:set |put )?(?:an |the |my )*alarm (?:for |at |to )?$N(?: (\\d\\d))?(?: ?(a ?m|p ?m|in the morning|in the evening|o clock))?|wake me(?: up)? at $N(?: (\\d\\d))?(?: ?(a ?m|p ?m|in the morning|o clock))?", true) { alarm(it) },
        // Music
        Rule("(?:play|resume|continue|start)(?: the| my| some)? (?:music|song|playback|video)", act = phone("PLAY")),
        Rule("pause(?: the| it)?(?: music| song| video)?|stop the (?:music|song|video)", act = phone("PAUSE")),
        Rule("(?:play )?(?:the )?next (?:song|track)|skip(?: this)?(?: song| track)?", act = phone("NEXTTRACK")),
        Rule("(?:play )?(?:the )?previous (?:song|track)", act = phone("PREVTRACK")),
        // Camera
        Rule("take (?:a |another |one more )?(?:photo|picture|pic)(?: of (?:this|that|it))?", true, lines("OPEN Camera", "TAP \"Take picture\"")),
        // Other
        Rule("close(?: this| the) (?:app|application)|(?:exit|leave|quit)(?: this| the)? (?:app|application)", true) { Act.Global("HOME") },
        Rule("repeat(?: that| it)?|say (?:it|that) again|what did you (?:just )?say", act = phone("REPEAT")),
        Rule("what can (?:you do|i say)|help|help me", act = phone("HELP")),
        Rule("(?:what s|how s|show me|check|what is)(?: the)? weather(?: like)?(?: today| outside)*|weather") { Act.Url(google("weather")) },
        Rule("(?:google|googeln?|search (?:the web|google|online|the internet) for|look up|suche(?: im internet)? nach)(?: nach)? (.+)", true) { m -> Act.Url(google(m[0])) },
        Rule("(?:find|search(?: for)?|play|show(?: me)?|look up|open) (.+) on you ?tube|(?:search|open) you ?tube(?: and (?:search|look))? for (.+)", true) { Act.Phone("YOUTUBE", it.last()) },
        Rule("(?:navigate|directions|take me|how do i get|show me the way|route|drive)(?: me)?(?: (?:in|on|with|using) (?:google )?maps)? to (.+?)(?: (?:in|on|with|using) (?:google )?maps)?", true) { Act.Phone("MAPS", it.last()) },
        // Deutsch
        // Sound
        Rule("(?:stell |mach |dreh )?(?:die |den )?(?:lautstärke|ton|sound) (?:auf )?(\\d+)(?: prozent)?", true) { Act.Phone("VOLUME", it[0]) },
        Rule("(?:stell |mach |dreh )?(?:die |den )?(?:lautstärke|ton|sound) (?:auf )?(?:max(?:imum)?|voll)|volle lautstärke|volle pulle", act = phone("VOLUME", "100")),
        Rule("lauter(?: machen)?|(?:mach|dreh) es lauter|(?:mach |dreh |stell )?(?:den |die |das )?(?:ton|sound|lautstärke) (?:lauter|hoch|rauf|erhöhen)|(?:erhöhe|steigere) (?:die )?lautstärke", act = phone("VOLUME", "up")),
        Rule("leiser(?: machen)?|(?:mach|dreh) es leiser|(?:mach |dreh |stell )?(?:den |die |das )?(?:ton|sound|lautstärke) (?:leiser|runter|niedriger|senken)|(?:verringere|senke) (?:die )?lautstärke", act = phone("VOLUME", "down")),
        Rule("stumm(?: schalten)?|lautlos|(?:den |das )?(?:ton|sound) (?:aus|ausschalten)|(?:das )?handy auf stumm|auf stumm schalten|leise", act = phone("MUTE")),
        Rule("(?:den |das )?(?:ton|sound) (?:wieder )?an|stumm (?:aus|beenden)|lautstärke an|ton anmachen", act = phone("UNMUTE")),
        Rule("vibrationsmodus|vibration(?: an)?|vibrieren", act = phone("VIBRATE")),
        // Light, screen
        Rule("(?:mach |schalte |dreh )?(?:die )?taschenlampe (?:an|einschalten)|(?:mach |schalte )?(?:das )?(?:licht|taschenlicht) (?:an|einschalten)", act = phone("FLASHLIGHT", "on")),
        Rule("(?:mach |schalte |dreh )?(?:die )?taschenlampe (?:aus|ausschalten)|(?:mach |schalte )?(?:das )?(?:licht|taschenlicht) (?:aus|ausschalten)", act = phone("FLASHLIGHT", "off")),
        Rule("taschenlampe|taschenlicht|licht", act = phone("FLASHLIGHT")),
        Rule("(?:mach |erstelle )?(?:einen |ein )?(?:screenshot|bildschirmfoto|bildschirmaufnahme)|(?:den )?bildschirm (?:fotografieren|aufnehmen)", act = phone("SCREENSHOT")),
        Rule("(?:das )?(?:handy |telefon |display |bildschirm )?sperren|(?:den )?(?:bildschirm|display) (?:aus|ausschalten)|bildschirm aus", act = phone("LOCK")),
        Rule("(?:das )?(?:handy |telefon |display |bildschirm )?entsperren|(?:den )?(?:bildschirm|display) (?:an|einschalten)|handy wecken|bildschirm an", act = phone("UNLOCK")),
        Rule("(?:die )?(?:schnelleinstellungen|schnelle einstellungen|schnellzugriff)(?: öffnen)?", act = phone("QUICKSETTINGS")),
        Rule("(?:stell |mach |dreh )?(?:die )?(?:bildschirmhelligkeit|displayhelligkeit|helligkeit) (?:auf )?(\\d+)(?: prozent)?", true) { Act.Phone("BRIGHTNESS", it[0]) },
        Rule("heller(?: machen)?|(?:mach|dreh) (?:es |den bildschirm |das display )?heller|(?:erhöhe|steigere) (?:die )?helligkeit|helligkeit (?:hoch|rauf|erhöhen)", act = phone("BRIGHTNESS", "up")),
        Rule("dunkler(?: machen)?|dimmer(?: machen)?|(?:mach|dreh) (?:es |den bildschirm |das display )?(?:dunkler|dimmer)|(?:verringere|senke) (?:die )?helligkeit|helligkeit (?:runter|niedriger)|bildschirm dimmen", act = phone("BRIGHTNESS", "down")),
        // Messages
        Rule("(?:habe ich |gibt es |sind da )?(?:neue |ungelesene |irgendwelche )?(?:nachrichten|benachrichtigungen|mitteilungen)|(?:etwas|was) neues(?: für mich)?", act = phone("INBOX")),
        Rule("von wem(?: ist (?:die|das|diese))?|wer hat(?: mir)? (?:geschrieben|getextet|eine nachricht geschickt)|von wem ist die nachricht", act = phone("WHO")),
        Rule("(?:lies(?: mir)? )?(?:die |meine |letzte |neueste |ungelesene )?(?:nachricht|nachrichten|benachrichtigung)(?: vor)?|lies(?: das | es)? vor|was steht in der nachricht|was hat (?:er|sie|die person) geschrieben|was sagt (?:die nachricht|er|sie)", act = phone("READ")),
        Rule("(?:die )?nächste (?:nachricht|benachrichtigung)", act = phone("NEXT")),
        Rule("(?:antworte|antworten|erwidere|schreib(?: ihm| ihr| ihnen)? zurück)(?: auf (?:die |diese |das )?(?:nachricht|nachrichten|benachrichtigung)?| (?:ihm|ihr|ihnen)| mal)*", true, phone("REPLY")),
        // Mail
        Rule("(?:öffne |zeig(?: mir)? |lies |check )?(?:meine |die )?(?:e ?mails?|mail|postfach|posteingang)|(?:habe ich )?(?:neue )?(?:e ?mails?|mails)", act = phone("MAILBOX")),
        Rule("(?:schreib|verfasse|erstelle|neue)(?: mir)?(?: eine | ein )?(?:neue )?(?:e ?mail|mail)", true, phone("MAIL")),
        // Time
        Rule("wie spät ist es|wie viel uhr ist es|wieviel uhr(?: ist es)?|(?:sag mir )?die uhrzeit|uhrzeit", act = phone("TIME")),
        Rule("welches datum(?: ist heute)?|welcher tag ist(?: heute)?|was für ein tag ist heute|das datum|welchen tag haben wir", act = phone("DATE")),
        Rule("(?:wie viel |wieviel )?(?:akku|batterie)(?:stand| status| voll| leer)?(?: habe ich| haben wir| hat mein handy| hat das handy| ist noch)?|ladezustand|(?:wie viel |wieviel )prozent (?:hat (?:mein|der) )?(?:akku|handy)", act = phone("BATTERY")),
        Rule("(?:stell |starte |setz(?:e)? )?(?:einen |den |mir einen )?timer (?:für |auf )?$N (seconds?|minutes?|hours?|sekunden?|minuten?|stunden?)", true) { timer(it[0], it[1]) },
        Rule("(?:stell |starte |setz(?:e)? )?(?:einen |den |mir einen )?$N (seconds?|minutes?|hours?|sekunden?|minuten?|stunden?)(?: timer| lang)?", true) { timer(it[0], it[1]) },
        Rule("(?:stell |setz(?:e)? )?(?:einen |den |mir einen )?wecker (?:für |auf |um )?$N(?: (\\d\\d))?(?: ?(uhr|morgens|früh|abends|nachmittags))?|weck mich um $N(?: (\\d\\d))?(?: ?(uhr|morgens|früh))?", true) { alarm(it) },
        // Music
        Rule("(?:spiel |starte |mach )?(?:die |meine )?(?:musik|ein lied|einen song)(?: abspielen| spielen| an)?", act = phone("PLAY")),
        Rule("pause|(?:die )?musik (?:pausieren|anhalten|aus)|stopp die musik", act = phone("PAUSE")),
        Rule("(?:nächster|nächstes|der nächste) (?:song|lied|titel)|überspringen", act = phone("NEXTTRACK")),
        Rule("(?:vorheriger|voriges|der vorherige) (?:song|lied|titel)|vorheriges lied", act = phone("PREVTRACK")),
        // Camera
        Rule("(?:mach |nimm )?(?:ein |ein neues )?(?:foto|bild)(?: auf| machen)?|foto machen|bild aufnehmen", true, lines("OPEN Camera", "TAP \"Take picture\"")),
        // Other
        Rule("(?:schließe|beende|verlasse)(?: die| diese)? app|app (?:schließen|beenden)", true) { Act.Global("HOME") },
        Rule("wiederhole(?: das)?|nochmal|sag(?: das)? nochmal|was hast du (?:gerade )?gesagt|wiederholen", act = phone("REPEAT")),
        Rule("was kannst du(?: alles)?|hilfe|hilf mir", act = phone("HELP")),
        Rule("(?:wie ist das )?wetter(?: heute| draußen| morgen)?|wettervorhersage", true) { Act.Url(google("wetter")) },
        Rule("(?:finde|suche|spiel|zeig(?: mir)?|öffne) (.+) auf you ?tube|(?:suche |öffne )?you ?tube(?: und suche)? nach (.+)", true) { Act.Phone("YOUTUBE", it.last()) },
        Rule("(?:navigiere|route|fahre|bring mich|wie komme ich)(?: mit (?:google )?maps)?(?: nach| zu| zum| zur)? (.+?)(?: in (?:google )?maps| mit (?:google )?maps)?", true) { Act.Phone("MAPS", it.last()) },
    )

    private val openApp = Regex("(?:open|launch|start|run|go to|switch to|show me|show)(?: up)?(?: the| my)? (.+?)(?: app| application)?|(?:öffne|oeffne|starte|geh zu|wechsle zu|zeig(?:e| mir)?|rufe?)(?: mal)?(?: (?:die|den|das|meine?))? (.+?)(?: app| anwendung)?")
    private val reply = Regex("^(?:ok |okay |please )?(?:reply|answer|respond|write back|text back)(?: to)?(?: him| her| them| it| the message| this)*\\s*(?::|,|with|saying|and say|that)\\s*(?:that )?(.+)$", RegexOption.IGNORE_CASE)
    private val replyDe = Regex("^(?:ok |okay |bitte )?(?:(?:antworte?|antworten|schreib(?: ihm| ihr| ihnen)?(?: zurück)?)\\s*(?::|,|mit|und sag(?:e)?|dass|das)\\s*|(?:sag(?:e)? (?:ihm|ihr|ihnen))\\s+)(.+)$", RegexOption.IGNORE_CASE)
    private val keep = Regex("^(?:ok |okay |please )?remember(?: this| that)?\\s*[:,]?\\s+(?!to )(.+)$", RegexOption.IGNORE_CASE)
    private val keepDe = Regex("^(?:ok |okay |bitte )?merk(?:e)?(?: dir)?(?: das| dies)?\\s*[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val keepLast = Regex("remember(?: this| that| it)?(?: for next time)?|remember how you did (?:it|this|that)")
    private val keepLastDe = Regex("^(?:merk(?:e)? dir (?:das|dies)|behalt(?:e)? das)(?: für nächstes mal)?$|merk(?:e)? dir,? wie du das (?:gemacht hast|machst)", RegexOption.IGNORE_CASE)

    fun parse(raw: String, knowsApp: (String) -> Boolean = { false }): Hit? {
        val said = raw.trim().trimEnd('.', '!', '?')
        reply.find(said)?.let { return Hit(Act.Phone("REPLY", it.groupValues[1].trim()), true) }
        replyDe.find(said)?.let { return Hit(Act.Phone("REPLY", it.groupValues[1].trim()), true) }
        val t = plain(raw)
        if (keepLast.matches(t) || keepLastDe.matches(t)) return Hit(Act.Phone("REMEMBER"), true)
        keep.find(said)?.let { return Hit(Act.Phone("REMEMBER", it.groupValues[1].trim()), true) }
        keepDe.find(said)?.let { return Hit(Act.Phone("REMEMBER", it.groupValues[1].trim()), true) }
        // "Unlock the..." has one more word coming.
        if (t.substringAfterLast(' ') in setOf("the", "my", "a", "to", "der", "die", "das", "ein", "eine", "einen", "dem", "den", "mein", "meine", "dein", "deine", "zu", "zur", "zum", "nach", "auf", "mit", "für")) return null
        for (r in rules) {
            val m = r.re.matchEntire(t) ?: continue
            r.act(m.groupValues.drop(1).filter { it.isNotEmpty() })?.let { return Hit(it, r.open) }
        }
        val app = openApp.matchEntire(t)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        if (app != null && knowsApp(app)) return Hit(Act.Open(app), true)
        // A famous app that isn't here: say so at once instead of sending Gemini to look for it.
        if (app != null) Apps.famous(app)?.let { return Hit(Act.Phone("MISSING", it), true) }
        return null
    }

    private val atOnce = setOf("ALARM", "TIMER", "VOLUME", "BRIGHTNESS", "MUTE", "UNMUTE", "VIBRATE", "FLASHLIGHT", "PLAY", "PAUSE")
    /** What may follow a finished command. Without one of these the words may still belong to it: "turn the volume up on the TV". */
    private val goesOn = Regex("^(?:(?:and|then|also|und|dann|danach|auch|außerdem) )*(?:turn|set|show|open|wake|find|play|pause|take|go|call|tell|search|look|start|write|make|read|check|get|give|put|switch|navigate|google|mute|what|how|when|mach|stelle|stell|zeig|öffne|wecke|finde|spiele|spiel|pausiere|nimm|geh|ruf|sag|suche|schau|starte|schreib|lies|prüf|gib|setz|schalte|navigiere|wie|was|wann|wo|wer|warum|kannst|bitte) .*")

    /** The simple things at the start of a longer wish: "wake me up at 7, turn the volume up and show me Tokyo". The phone does them while Gemini is still reading. */
    fun head(raw: String): List<Act.Phone> {
        var w = plain(raw).split(' '); val out = ArrayList<Act.Phone>()
        while (w.size > 2) {
            val k = (minOf(10, w.size - 2) downTo 2).firstOrNull { n ->
                goesOn.matches(w.drop(n).joinToString(" ")) && (parse(w.take(n).joinToString(" "))?.act as? Act.Phone)?.let { it.what in atOnce } == true
            } ?: break
            out += parse(w.take(k).joinToString(" "))!!.act as Act.Phone
            w = plain(w.drop(k).joinToString(" ")).split(' ')
        }
        return out
    }

    private val openFirst = Regex("(?:(?:open|launch|go to)(?: up)?(?: the| my)?|(?:öffne|oeffne|starte|geh zu|wechsle zu)(?: mal)?(?: die| den| das| meine?)?) (.+?) (?:and|und)(?: .*)?")
    private val sites = mapOf("google flights" to "https://www.google.com/travel/flights?hl=en&curr=EUR")
    /** The app or page at the start of a sentence that is still going on. Opening it can't hurt, and it is ready when the sentence ends. */
    fun opening(raw: String, knowsApp: (String) -> Boolean): Act? {
        val name = openFirst.matchEntire(plain(raw))?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: return null
        return sites[name]?.let { Act.Url(it) } ?: if (knowsApp(name)) Act.Open(name) else null
    }

    private fun google(q: String) = "https://www.google.com/search?q=" + java.net.URLEncoder.encode(q, "UTF-8")

    private val numbers = HashMap<String, Int>().apply {
        "one two three four five six seven eight nine ten eleven twelve".split(' ').forEachIndexed { i, w -> put(w, i + 1) }
        putAll(mapOf("a" to 1, "an" to 1, "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "forty five" to 45, "fifty" to 50, "sixty" to 60, "ninety" to 90))
        putAll(mapOf("ein" to 1, "eins" to 1, "eine" to 1, "einen" to 1, "zwei" to 2, "drei" to 3, "vier" to 4, "fünf" to 5, "sechs" to 6, "sieben" to 7, "acht" to 8, "neun" to 9, "zehn" to 10, "elf" to 11, "zwölf" to 12, "fünfzehn" to 15, "zwanzig" to 20, "dreißig" to 30, "vierzig" to 40, "fünfzig" to 50, "sechzig" to 60, "neunzig" to 90))
    }
    private fun number(s: String) = s.toIntOrNull() ?: numbers[s]
    private fun timer(n: String, unit: String): Act? {
        val v = number(n) ?: return null
        val sec = when { unit.startsWith("second") || unit.startsWith("sek") -> 1; unit.startsWith("minute") || unit.startsWith("min") -> 60; else -> 3600 }
        return Act.Phone("TIMER", (v * sec).toString())
    }
    private fun alarm(p: List<String>): Act? {
        var h = number(p.getOrNull(0) ?: return null) ?: return null
        val m = p.drop(1).firstNotNullOfOrNull { it.toIntOrNull() } ?: 0
        val part = p.drop(1).firstOrNull { it.toIntOrNull() == null }?.replace(" ", "")
        if (h > 23 || m > 59) return null
        if (h < 12 && part in setOf("pm", "intheevening", "abends", "nachmittags", "abend")) h += 12
        if (h == 12 && part in setOf("am", "inthemorning", "morgens", "früh", "frueh")) h = 0
        return Act.Phone("ALARM", "%02d:%02d".format(h, m))
    }
}

/** Finds the app somebody means, also when they use another name for it or the recognizer got a letter wrong. */
object Apps {
    /** Other names for an app: single words before the first |, longer names after it. */
    private val also = mapOf(
        "whatsapp" to "whatsup|whats app|what s up|what s app", "messenger" to "|facebook messenger", "youtube" to "|you tube", "yt music" to "music|youtube music|you tube music",
        "chrome" to "browser|google chrome", "gmail" to "mail email|g mail|e mail", "clock" to "alarms|uhr", "maps" to "|google maps|karten|karte", "phone" to "dialer|telefon", "messages" to "sms|nachrichten",
        "samsung notes" to "notes|notizen", "translate" to "translator|google translate", "photos" to "|google photos|fotos", "drive" to "|google drive", "my files" to "files|dateien",
        "calculator" to "rechner|taschenrechner", "camera" to "kamera|fotoapparat", "settings" to "einstellungen|optionen", "contacts" to "kontakte|telefonbuch", "gallery" to "galerie|bilder",
        "play store" to "|play market|google play", "voice recorder" to "recorder", "reminder" to "reminders", "instagram" to "insta", "x" to "twitter",
    ).flatMap { (app, w) -> (w.substringBefore('|').split(' ') + w.split('|').drop(1)).filter { it.isNotBlank() }.map { it to app } }.toMap()

    private val chats = setOf("whatsapp", "telegram", "viber", "messenger", "instagram", "facebook", "spotify", "netflix", "reddit", "discord", "tiktok")
    fun famous(name: String): String? = Screen.norm(name).let { also[it] ?: it }.takeIf { it in chats }?.replaceFirstChar { it.uppercase() }

    /** The place of the app in [labels] (already normalized), or -1. */
    fun find(name: String, labels: List<String>): Int {
        val q = Screen.norm(name)
        if (q.isEmpty()) return -1
        val names = listOfNotNull(q, also[q])
        // "Samsung Notes" may simply be called "Notes", and the other way round.
        for (w in (names + names.map { it.removePrefix("samsung ").removePrefix("google ") }).distinct()) {
            labels.indexOf(w).let { if (it >= 0) return it }
            labels.indices.filter { labels[it].startsWith(w) }.minByOrNull { labels[it].length }?.let { return it }
            labels.indices.filter { " ${labels[it]} ".contains(" $w ") }.minByOrNull { labels[it].length }?.let { return it }
            // A letter or two misheard.
            if (w.length >= 6) labels.indices.map { it to distance(w, labels[it]) }.filter { it.second <= w.length / 5 }.minByOrNull { it.second }?.let { return it.first }
        }
        return -1
    }

    private fun distance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 3) return 99
        var up = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { val row = IntArray(b.length + 1); row[0] = i
            for (j in 1..b.length) row[j] = minOf(up[j] + 1, row[j - 1] + 1, up[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            up = row }
        return up[b.length]
    }
}
