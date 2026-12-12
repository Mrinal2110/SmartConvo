package app.smartconvo.engine.qa

import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome

/**
 * The human side of a chat: greetings, "are you there", thanks, goodbyes, questions about the bot,
 * requests for an opinion (declined politely, since answers only come from the documents) and rude
 * messages (answered calmly). Only whole messages are matched, so "hi, what is the total?" is still a
 * question. These turns never change what follow-up questions refer to.
 */
object SmallTalk {
    fun reply(message: String): AnswerRecord? {
        val m = message.trim().lowercase().replace('’', '\'').replace(Regex("\\s+"), " ")
        if (m.isEmpty() || m.length > 120) return null
        val text = when {
            BYE.matches(m) -> "Bye! Your documents stay on your phone whenever you need them again."
            THANKS.matches(m) -> "You're welcome! Ask me anything else whenever you like."
            HOW_ARE_YOU.matches(m) -> "I'm doing well, thanks for asking. What would you like to know from your documents?"
            THERE.matches(m) -> "Yes, I'm here. What would you like to know?"
            GREETING.matches(m) -> "Hi! Ask me anything about your documents."
            ABOUT.matches(m) -> "I'm SmartConvo. I answer questions from the documents on your phone, without the internet. Ask me about a date, an amount, a name or a rule in them."
            OK.matches(m) -> "Okay. Anything else you'd like to know?"
            RUDE.containsMatchIn(m) -> "Sorry that wasn't helpful. Try asking another way, for example with a word you can see in the document."
            OPINION.containsMatchIn(m) -> "I'd rather not give an opinion, because I only go by what your documents say. I can give you the facts, though, like prices, dates and terms, so you can decide."
            else -> return null
        }
        return AnswerRecord(Outcome.CLARIFICATION, text, text)
    }

    private fun r(p: String) = Regex(p)
    private const val END = "[\\s!.?,:)]*"
    private const val NAME = "(?:\\s+(?:there|bot|buddy|friend|smartconvo|again|all))?"
    private val GREETING = r("^(?:hi+|hello+|hey+|hiya|namaste|namaskar|yo|good (?:morning|afternoon|evening)|greetings)$NAME$END$")
    private val HOW_ARE_YOU = r("^(?:(?:hi|hello|hey)[,!]?\\s+)?(?:how are you|how r u|how are you doing|how's it going|how is it going|kaise ho|how do you do)(?: today)?$END$")
    private val THERE = r("^(?:(?:hi|hello|hey)[,!]?\\s+)?(?:are you there|you there|r u there|anyone there|are you listening|can you hear me)$END$")
    private val THANKS = r("^(?:ok(?:ay)?[,]?\\s+)?(?:thanks|thank you|thank u|thx|ty|tysm|dhanyavad|shukriya|great|cool|nice|awesome|perfect|got it|that helps|that's helpful|very helpful)(?: so much| a lot| very much)?(?:[,!.]?\\s*(?:that's|thats) (?:great|helpful|perfect))?$END$")
    private val BYE = r("^(?:(?:ok(?:ay)?|thanks|thank you|thx)[,!.]?\\s+)*(?:bye+|goodbye|good bye|bye bye|see you|see ya|good night|that's all|thats all|nothing else|that is all|i'm done|im done|done for now|talk later)(?: for now| then)?(?:[,!.]?\\s*(?:thanks|thank you|thx)(?: so much| a lot)?)?$END$")
    private val ABOUT = r("^(?:who are you|what are you|what is your name|what's your name|what can you do|how do you work|what do you do|are you a bot|are you human)$END$")
    private val OK = r("^(?:ok|okay|k|hmm+|alright|fine|sure|right)$END$")
    private val RUDE = r("\\b(?:stupid|idiot|dumb|useless|shut up|nonsense|rubbish|bakwas|pagal|worst bot|you suck|hate you)\\b")
    private val OPINION = r("\\b(?:what do you think|do you think|how do you feel|your (?:opinion|view|take)|would you (?:recommend|suggest|choose)|do you like|do you recommend|is (?:it|this|that|he|she) (?:worth it|a good (?:idea|deal|investment|buy|choice|candidate))|should i (?:sign|trust|hire|accept|take it))\\b")
}
