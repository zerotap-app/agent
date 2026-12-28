package com.inscode.zerotap.agent.api

/**
 * Recognises chat apps' liveness signals: someone typing or recording ("typing…", "Tom pisze…",
 * "recording audio…") and presence lines ("online", "last seen today at 3:56 pm").
 *
 * Waiting for a reply should not wake up for these. They come and go while the other person is
 * still writing, and waking on them costs a model call only to wait again; the reply itself is
 * what counts, and it changes the screen on its own. Covers English and Polish, plus a few other
 * common languages.
 */
object PresenceIndicators {

    fun matches(text: String?): Boolean {
        val value = text?.trim()?.lowercase() ?: return false
        if (value.isEmpty() || value.length > MAX_LENGTH) return false
        return TYPING.matches(value) || PRESENCE.matches(value)
    }

    /**
     * "typing…", "Tom is typing...", "pisze…", "nagrywa audio…", or the word alone. An ordinary
     * message that merely ends with such a word ("Kasia pisze") has no ellipsis and is not matched.
     */
    private val TYPING = Regex(
        """^(?:[\p{L}\p{N} ,.'-]{1,40} )?(?:typing|is typing|are typing|recording audio|recording video|recording|pisze|piszą|nagrywa(?: audio| dźwięk| wideo)?|escribiendo|grabando audio|digitando|gravando áudio|schreibt|nimmt audio auf|écrit|enregistre) ?(?:…|\.{3})$|^(?:typing|pisze|piszą|escribiendo|digitando|schreibt)$"""
    )

    /** "online", "w sieci", "last seen …", "ostatnio widziany/a …", "active now". */
    private val PRESENCE = Regex(
        """online|w sieci|en línea|en ligne|active now|aktywny teraz|aktywna teraz|last seen.*|ostatnio (widzian|aktywn).*|zuletzt online.*|visto por última vez.*|vu\(e\) pour la dernière fois.*"""
    )

    private const val MAX_LENGTH = 60
}
