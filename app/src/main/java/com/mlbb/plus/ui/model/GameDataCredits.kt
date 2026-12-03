package com.mlbb.plus.ui.model

/**
 * The credit the game data requires, and the line that says what this project is not.
 *
 * The win/pick/ban numbers in the catalogue come from a third party that reads the
 * game's public services, so a reader of the numbers has to be able to see where they
 * came from and what this app is not. The wording lives here so the Settings screen,
 * the update card and the catalogue all say exactly the same thing.
 */
object GameDataCredits {

    /** Where the data comes from. */
    const val ATTRIBUTION = "Data from Rone Arena API. Game data © Moonton."

    /** What this project is not. */
    const val NON_AFFILIATION =
        "MLBB Plus is an independent fan project. It is not affiliated with, " +
            "endorsed by, or sponsored by Moonton or Rone Arena."

    /** The extra sentence the credits card adds after the non-affiliation line. */
    const val NON_AFFILIATION_DETAIL =
        " The win/pick/ban figures are an unofficial aggregation of the game's public " +
            "services, not the publisher's own statistics, and they shift daily."
}
