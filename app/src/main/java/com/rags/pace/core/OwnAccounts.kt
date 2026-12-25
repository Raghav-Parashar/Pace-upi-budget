package com.rags.pace.core

/** Tells money moved between the user's own accounts from money spent or received. */
object OwnAccounts {
    private fun words(name: String): Set<String> =
        name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.toSet()

    /**
     * [marked] are the payees the user said are their own, by lower-cased UPI ID or name. [myName] is the
     * name in Settings; a single word is ignored because too many people share a first name.
     */
    fun isMine(name: String, upiId: String, marked: Set<String>, myName: String): Boolean {
        if (name.isBlank()) return false
        if (Classifier.keysFor(name, upiId).any { it in marked }) return true
        val mine = words(myName)
        return mine.size >= 2 && words(name) == mine
    }
}
