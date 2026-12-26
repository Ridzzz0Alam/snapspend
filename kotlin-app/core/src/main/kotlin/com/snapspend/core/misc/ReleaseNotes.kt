package com.snapspend.core.misc

/** What changed in one version, for Settings, What's new (D148). [date] is YYYY-MM-DD. */
data class ReleaseNote(
    val version: String,
    val date: String,
    val changes: List<String>,
)

/**
 * Every version, newest first. The first entry must be the version in `app/build.gradle.kts` (a test checks it).
 * Before the Kotlin app every build called itself 1.0.0; those got their own numbers later (D166).
 */
val RELEASE_NOTES: List<ReleaseNote> =
    listOf(
        ReleaseNote(
            "2.7.0",
            "2026-12-26",
            listOf(
                "Logos for the stores and services you use most, such as Tesco, Lidl, Aldi, SPAR, TEDi, McDonald's, the University of Debrecen, Telekom and Yettel, and local shops such as Kohinoor and Kashmiri Bazar.",
                "A notification 10 minutes after a Google Wallet payment that has no receipt, also with the app closed.",
                "The daily total lists the day's stores with their logos, your balance and the month so far.",
                "Insights is now called Analytics.",
                "Fine banknote lines on the balance card and the offline page instead of the honeycomb.",
                "Home shows the days by week as small calendar pages, with a chart, the week's total and the logos of the stores. Latest lists every expense of the month.",
                "The notifications page shows payments as tickets, with the total that waits for a receipt.",
                "The bell on Home turns gold and shows its number inside the button when something is waiting.",
                "Google Wallet payments in euros and dollars are saved in their own currency.",
                "The Excel export has extra sheets for expenses in EUR and USD and for transfers.",
                "Many bugs fixed, among them saving twice with a double tap, sync missing card changes, and lost weights and sizes when editing an expense with one item.",
            ),
        ),
        ReleaseNote(
            "2.6.0",
            "2026-12-26",
            listOf(
                "A card at the top tells you when the phone is offline. Tap it for the reason and the way back online.",
                "Payments without a receipt slide in as a card at the top and no longer cover the screen.",
                "Smaller buttons in the whole app.",
            ),
        ),
        ReleaseNote(
            "2.5.0",
            "2026-12-22",
            listOf(
                "Settings shows the version of the app and what changed in each version.",
            ),
        ),
        ReleaseNote(
            "2.4.0",
            "2026-12-22",
            listOf(
                "Every card has its own balance and currency. The main balance is all cards together.",
                "Tap the main balance for your cards, how the balance came about and the money records.",
                "Add, edit, remove and arrange cards, and pick a default card.",
                "Choose which card paid for a manual expense.",
                "Customise cards with bank designs, colours or a photo with private details covered.",
                "The calendar on Home shows what was spent each day.",
                "Shorter texts in the whole app.",
            ),
        ),
        ReleaseNote(
            "2.3.2",
            "2026-12-18",
            listOf(
                "Screens slide in from the right, and the back gesture follows your finger.",
                "Insights shows a pie chart or bar graph by category.",
            ),
        ),
        ReleaseNote(
            "2.3.1",
            "2026-12-18",
            listOf(
                "The daily total notification makes a sound again.",
                "New cash register bell and coins sound.",
            ),
        ),
        ReleaseNote(
            "2.3.0",
            "2026-12-17",
            listOf(
                "New honey and black look, in light and dark mode, with one main card on Home.",
                "Top Categories on Home shows the three biggest of the month.",
                "Home shows expenses by date or the latest entries first.",
                "After you save an expense, Home opens its day.",
            ),
        ),
        ReleaseNote(
            "2.1.1",
            "2026-12-17",
            listOf(
                "The app was rebuilt as a native Android app.",
                "Retake photo when you review a receipt.",
                "A backup model reads the receipt when the chosen Gemini model is slow or busy.",
                "Expenses show the real card number instead of the Google Wallet one.",
                "New app icon.",
            ),
        ),
        ReleaseNote(
            "1.10.1",
            "2026-12-11",
            listOf(
                "Smaller buttons on notifications.",
                "Texts in the whole app have one size and weight.",
            ),
        ),
        ReleaseNote(
            "1.10.0",
            "2026-12-11",
            listOf(
                "Expenses in EUR and USD, kept apart from the forint totals.",
                "Add expense asks for the item first, then the category and store.",
                "The time is filled in by itself and shown as AM or PM.",
                "Daily Log, Insights, Items and Settings in the new style.",
            ),
        ),
        ReleaseNote(
            "1.9.0",
            "2026-12-11",
            listOf(
                "New look for the whole app, with a bottom bar and a raised + button.",
                "Home is an overview with the day list.",
            ),
        ),
        ReleaseNote(
            "1.8.0",
            "2026-12-09",
            listOf(
                "Match a payment with a receipt photo from either phone via From Cloud.",
                "Receipt photos that are no longer on the phone load from the cloud.",
            ),
        ),
        ReleaseNote(
            "1.7.0",
            "2026-12-09",
            listOf(
                "Transfers and passes, with a reminder before a pass ends.",
                "Eight new categories.",
            ),
        ),
        ReleaseNote(
            "1.6.0",
            "2026-12-09",
            listOf(
                "System, light and dark mode.",
                "The refreshed look on Daily Log, Items, Insights, Settings and Sync.",
            ),
        ),
        ReleaseNote(
            "1.5.0",
            "2026-12-09",
            listOf(
                "New notifications pop up once when you open the app.",
                "Icons for stores, and redesigned Settings.",
            ),
        ),
        ReleaseNote(
            "1.4.0",
            "2026-12-09",
            listOf(
                "A bell on Home for Google Wallet payments that need a receipt or may be counted twice.",
                "Google Wallet payments wait 3 minutes, so a receipt scanned right away is linked to them.",
            ),
        ),
        ReleaseNote(
            "1.3.0",
            "2026-12-01",
            listOf(
                "New Home with the main balance, the month's expenses and round buttons.",
            ),
        ),
        ReleaseNote(
            "1.2.0",
            "2026-12-01",
            listOf(
                "Main balance with Set balance and Add money, synced between phones.",
            ),
        ),
        ReleaseNote(
            "1.1.0",
            "2026-12-01",
            listOf(
                "Scan receipt, From gallery and Add expense on Home.",
                "Receipt photos to compare when you match a Google Wallet payment.",
            ),
        ),
        ReleaseNote(
            "1.0.0",
            "2026-12-01",
            listOf(
                "Daily total notification at 23:30.",
                "Match a Google Wallet payment with a saved expense, and a check for duplicates.",
                "Keep receipt photos for 1 month or 3 months.",
            ),
        ),
    )
