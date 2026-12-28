package com.psi.proofmewrong.p2p

import kotlin.random.Random

/**
 * Generates playful gamer-style nicknames (e.g. "QuantumFox42", "NeonOwl77")
 * similar to Google Play Games.
 */
object NicknameGenerator {

    private val adjectives = listOf(
        "Cosmic", "Quantum", "Neon", "Silent", "Mystic", "Astral",
        "Solar", "Lunar", "Turbo", "Crystal", "Shadow", "Pixel",
        "Velvet", "Echo", "Hyper", "Prism", "Cobalt", "Amber"
    )

    private val nouns = listOf(
        "Fox", "Owl", "Lynx", "Raven", "Falcon", "Wolf",
        "Panda", "Tiger", "Otter", "Hawk", "Phoenix", "Badger",
        "Dolphin", "Panther", "Viper", "Crane", "Spark", "Nova"
    )

    fun generate(random: Random = Random.Default): String {
        val adj = adjectives[random.nextInt(adjectives.size)]
        val noun = nouns[random.nextInt(nouns.size)]
        val number = random.nextInt(10, 100)
        return "$adj$noun$number"
    }
}
