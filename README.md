# Telegram Daily Check-in Bot (Spring Boot)

Bot Telegram realizzato in **Java 21 + Spring Boot 3** che richiede a un singolo utente designato di effettuare un check-in giornaliero tramite pulsante inline in un gruppo Telegram.

## Funzionalità

- **Utente singolo autorizzato:** solo l'utente configurato con `TARGET_USER_ID` può cliccare il pulsante di check-in; gli altri membri del gruppo ricevono un avviso di blocco.
- **Scadenza 24 ore:** se trascorrono 24 ore dall'ultimo check-in, il bot avvisa il gruppo menzionando l'utente.
- **Promemoria ogni 5 ore:** invia un reminder periodico nel gruppo con il tempo residuo (o il ritardo accumulato dopo la scadenza) e il pulsante pronto da cliccare.
- **Doppio fuso orario (Italia e Colombia):** ogni messaggio di promemoria, scadenza, stato (`/status`) o check-in completato mostra data e ora sia nel fuso orario italiano (`Europe/Rome`) sia in quello colombiano (`America/Bogota`).
- **Persistenza su file:** salva l'ultimo timestamp in `state.json` per mantenere il timer coerente anche dopo un riavvio.
- **Comandi integrati:**
  - `/info`: mostra `Chat ID` del gruppo e `User ID` di chi invia il comando.
  - `/status`: mostra lo stato attuale del timer e invia il pulsante di check-in.

## Variabili d'ambiente

| Variabile | Default | Descrizione |
| --- | --- | --- |
| `BOT_TOKEN` | — | Token fornito da [@BotFather](https://t.me/BotFather) |
| `GROUP_CHAT_ID` | `0` | ID del gruppo Telegram (es. `-1001234567890`) |
| `TARGET_USER_ID` | `0` | ID numerico Telegram dell'unico utente autorizzato |
| `TARGET_USER_NAME` | `Utente` | Nome mostrato nella menzione |
| `STATE_FILE` | `state.json` | Percorso del file di persistenza dello stato (`/data/state.json` in Docker) |

Gli intervalli (`check-interval-hours: 24` e `reminder-interval-hours: 5`) possono essere personalizzati in `src/main/resources/application.yml`.

---

## Avvio con Docker Compose (VPS o server locale)

1. Copia il file di esempio e compila le variabili:

```bash
cp .env.example .env
```

2. Per il setup iniziale (se non conosci ancora `GROUP_CHAT_ID` e `TARGET_USER_ID`), inserisci solo `BOT_TOKEN` in `.env`, lascia gli altri ID a `0`, avvia il container e invia `/info` nel gruppo dall'utente designato.

3. Aggiorna `.env` con gli ID ottenuti e avvia in background:

```bash
docker compose up -d --build
```

Per monitorare i log:

```bash
docker compose logs -f
```

Lo stato viene salvato automaticamente in `./data/state.json`.

---

## Deploy su Railway (cloud 24/7 da GitHub)

1. Carica il progetto su GitHub.
2. Su [railway.com](https://railway.com) seleziona **New Project -> Deploy from GitHub Repo** e scegli il repository (il `Dockerfile` viene rilevato automaticamente).
3. Nella scheda **Variables**, aggiungi `BOT_TOKEN`, `GROUP_CHAT_ID`, `TARGET_USER_ID`, `TARGET_USER_NAME` e `STATE_FILE=/data/state.json`.
4. Aggiungi un **Volume** sul servizio con Mount Path `/data` per preservare `state.json` tra i riavvii.

---

## Avvio locale senza Docker

Requisiti: Java 21+ e Maven 3.9+.

```bash
BOT_TOKEN="123456:ABC..." \
GROUP_CHAT_ID="-1001234567890" \
TARGET_USER_ID="123456789" \
TARGET_USER_NAME="NomeUtente" \
mvn spring-boot:run
```
