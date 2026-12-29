# Psi-App Konzept: „Psi-Connection – Proof me wrong“

Dieses Dokument fasst die Architektur- und Statistikspezifikation zusammen, aus der dieses Projekt entstanden ist:

1. **Systemische Abschirmung (Zero Sensory Leakage)**
   - Eingehende Benachrichtigungen werden über `NotificationListenerService` abgefangen und via `cancelNotification()` sofort verborgen.
   - Eingehende Anrufe werden über `CallScreeningService` abgefangen.
   - Individuelle Klingeltöne/Vibrationsmuster und externe Clients (Smartwatch/Desktop) gelten als Störfaktoren im Protokoll.

2. **Empirisches Design gegen kognitive Verzerrungen**
   - **Dynamische Basisrate $H_0$:** Jeder Kontakt erhält eine gleitende A-priori-Wahrscheinlichkeit $P(c)$ aus der lokalen Kommunikationshistorie.
   - **Auswertungsmetriken:** Surprisal ($-\log_2 P(c)$), Brier-Score, Frequenz-Baseline, Zufalls-Baseline und kumulativer Z-Score.
   - **Selection-Bias-Schutz:** Weggedrückte Overlays werden explizit als `SKIPPED` protokolliert.

3. **Freitext, Barnum-Schutz & Elo-Arena**
   - **Multi-Auswahl (Top-K) & Freitext:** Neben den Top-Kontakten sind Mehrfachwahlen und Freitext-Eindrücke (z. B. *„Scam-Anruf“*, *„Paketdienst“*) möglich.
   - **Forced-Choice Matching mit Decoys:** 1 echte anonymisierte Auflösung + 3 zufällige Decoys (25 % Zufallswahrscheinlichkeit) schalten den Barnum-Effekt aus.
   - **Datenschutz-Trennung:** Private Kontaktdaten verlassen das Gerät nie; der Arena-Modus arbeitet ausschließlich mit abstrahierten Kategorien (`EventCategory`) und freigegebenen anonymisierten Zusammenfassungen.
