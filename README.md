# Psi-Connection – Proof me wrong

Android-App (Kotlin + Jetpack Compose + Room) zur empirischen Überprüfung von Intuition/Vorahnungen bei eingehenden Nachrichten und Anrufen – mit dynamischer Basisrate ($H_0$), Surprisal-/Brier-Scoring, Skip-Bias-Schutz und verblindetem 1-aus-4-Decoy-Matching (Arena-Elo).

## Architektur

- **`PsiNotificationListenerService`** (`service/PsiNotificationListenerService.kt`): Fängt Benachrichtigungen getrackter Messenger-Apps ab, unterdrückt die System-Benachrichtigung sofort (Vermeidung von *Sensory Leakage*) und startet das Vorhersage-Overlay.
- **`PsiCallScreeningService`** (`service/PsiCallScreeningService.kt`): Nutzt `CallScreeningService` (Android 10+), um eingehende Anrufe vor der nativen Dialer-Anzeige abzufangen.
- **`OverlayPromptActivity` / `OverlayWindowService`** (`ui/OverlayPromptActivity.kt`): `< 3s`-Eingabe-UX mit Top-8-Kontakten (Multi-Auswahl Top-K), „Jemand anderes / Unbekannt“, Freitext-Feld, Konfidenz-Stufe (*Geraten* vs. *Bauchgefühl*) und explizitem *Skip*-Logging.
- **`StatisticalEngine`** (`domain/StatisticalEngine.kt`):
  - Gleitende 30-Tage-Basisrate $P(c)$ mit Laplace-Glättung
  - Gewichteter Top-K-Score ($w_k = 2^{-k}$), Surprisal ($-\log_2 P(c)$), Brier-Score
  - Vergleich gegen **Frequenz-Baseline** und **Zufalls-Baseline**
  - Kumulativer Poisson-Binomial-Z-Score über die Zeit
- **`ArenaEloEngine`** (`domain/ArenaEloEngine.kt`):
  - Verblindetes 1-aus-4-Decoy-Matching gegen den Barnum-Effekt (25 % Zufallsrate)
  - Schwierigkeitsgewichtetes Spieler-vs.-Event-Elo sowie paarweises Arena-Elo mit Bewerter-Zuverlässigkeitsfaktor
- **`PsiDatabase` & `ExportFormatter`** (`data/`): 100 % lokale SQLite/Room-Persistenz und CSV/JSON-Export für externe Permutationstests.

## Build & Tests

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
