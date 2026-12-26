# bidrag-cli

CLI-verktøy for bidrag. Kan brukes til å hente Azure AD-token/credentials for
bidrag-applikasjoner, lytte på og sende meldinger til Kafka-topics, kjøre API-kall mot
test-/q-miljøer basert på config-filer, og formatere Java/Kotlin-kode.

## Kom i gang

Kjør installasjonsskriptet fra roten av `bidrag-backend` (eller inne i `util/bidrag-cli`):

```shell script
./util/bidrag-cli/install.sh
```

Skriptet krever Node.js LTS og npm. Hvis én av dem mangler, viser skriptet hvordan de installeres for operativsystemet ditt.

Skriptet kjører `npm install` og `npm run build`, og legger til (eller oppdaterer) `bidrag-cli`-aliaset/funksjonen for Bash, Zsh eller Fish. Start ny terminal eller kjør `source ~/.zshrc` (evt. `~/.bashrc`).

Ved oppdateringer senere holder det å kjøre `./util/bidrag-cli/install.sh` på nytt (eller `npm run build` i `util/bidrag-cli`).

Favro-støtten krever Node.js 20 eller nyere.

## Kommandoer

### token / creds

Krever at du er logget på riktig Kubernetes-cluster med `kubectl` (dev-gcp/prod-gcp)
— clusteret avgjør hvilken Azure AD-tenant (dev/prod) token hentes fra.

Hent Azure AD access token (client credentials) for en applikasjon. Tokenet skrives ut
og kopieres automatisk til utklippstavlen:

```shell script
bidrag-cli token bidrag-person
```

Med eksplisitt scope:

```shell script
bidrag-cli token bidrag-dokument-journalpost --scope dev-fss.oppgavehandtering.oppgave
```

Hent Azure client id/secret for en app (lest fra miljøvariabler i kjørende pod):

```shell script
bidrag-cli creds bidrag-person
```

Med `-a` skrives alle `AZURE_`-miljøvariabler fra podden ut:

```shell script
bidrag-cli creds bidrag-person -a
```

### kafka

Lytt, send og administrer offsets for Kafka-topics. Legg til `--local` for å koble
mot en lokalt kjørende Kafka i stedet for cluster.

```shell script
# Lytt på et topic (--filter for tekstfilter, --offsett for start-offset)
bidrag-cli kafka consume mitt-topic --filter "søkestreng"

# Send en melding fra en JSON-fil til et topic
bidrag-cli kafka produce mitt-topic --message ./melding.json

# List alle tilgjengelige topics
bidrag-cli kafka list

# Vis offsets for et topic (evt. for en gitt consumer group)
bidrag-cli kafka offsets mitt-topic -g min-consumer-group

# Sett offset for en consumer group
bidrag-cli kafka set-offset mitt-topic -g min-consumer-group -o 42
```

### request

Kjør et API-kall mot bidrag-applikasjoner basert på en JSON-config-fil (URL, metode,
body, headers m.m.). Velg miljø med `--q1`/`--q2`:

```shell script
bidrag-cli request ./mockdata/requests/hent-vedtak.json --q1
```

### config

Sett eller vis global konfigurasjon for hvor mock-data, miljøvariabler og dokumenter
hentes fra (lagres lokalt via `electron-store`):

```shell script
bidrag-cli config --data-path mockdata/data
bidrag-cli config list
bidrag-cli config path
```

### formater-bisys / formater-ktlint

Kjører kodeformattering på det tilstøtende Java/Kotlin-prosjektet via Maven:

```shell script
# Formaterer bisys-kode med com.spotify.fmt:fmt-maven-plugin:format
bidrag-cli formater-bisys

# Formaterer Kotlin-kode med ktlint (antrun:run@ktlint)
bidrag-cli formater-ktlint
```

### db-copy

Kopierer maskerte databasedata mellom miljøer (f.eks. prod → q1/q2/localhost) med interaktiv veiviser, Nais proxy-kommandoer og automatisk gjenbrukbar kommando kopiert til utklippstavlen. Krever `psql` og støtter macOS, Linux og Windows (WSL):

```shell script
# Interaktiv veiviser (spør om scope, kilde, mål og viser proxy-/docker-kommandoer)
bidrag-cli db-copy behandling
bidrag-cli db-copy vedtak
bidrag-cli db-copy belopshistorikk
bidrag-cli db-copy grunnlag

# Vis Nais proxy- og Docker-kommandoer for en app
bidrag-cli db-copy grunnlag --print-proxy

# Kjør direkte med flagg (alle flagg sendes videre til underliggende skript)
bidrag-cli db-copy behandling --saksnummer 1234567 --dry-run
bidrag-cli db-copy vedtak --vedtaksid 12345 --dry-run
bidrag-cli db-copy grunnlag --person-id 12345678901 --dry-run
bidrag-cli db-copy behandling --help
```

### favro

Favro-klienten er integrert i `bidrag-cli`. Kommandoer videresendes direkte til
den medfølgende `favroclient`:

```shell script
bidrag-cli favro whoami
bidrag-cli favro orgs
bidrag-cli favro list --board "Hovedboard Bidrag"
bidrag-cli favro card NAV-30603
bidrag-cli favro comments NAV-30603
bidrag-cli favro help
```

#### Opprett eller oppdater Favro-token

Favro API godtar ikke NAV-/Azure AD-tokenet. Opprett et personlig API-token i
Favro før du logger inn:

1. Logg inn på Favro i nettleseren.
2. Åpne avataren, velg **My profile** og deretter fanen **API tokens**.
3. Opprett tokenet og kopier verdien; Favro viser det normalt bare én gang.
4. Kjør:

```shell script
bidrag-cli favro login
```

Verktøyet spør om NAV-eposten og skjuler tokeninndataene. Sjekk innloggingen med:

```shell script
bidrag-cli favro whoami
bidrag-cli favro orgs
```

Hvis autentisering feiler etter at et gammelt token har blitt byttet ut eller
tilbaketrukket, kjør `bidrag-cli favro login` på nytt. Ikke kjør kommandoer med
tokenet synlig på kommandolinjen. Tokenet lagres lokalt i
`~/.favrocli/credentials.json` (Windows: `%USERPROFILE%\.favrocli\credentials.json`)
base64-kodet og ikke kryptert. Filen må behandles som hemmelighet.

For å fjerne lagret innlogging:

```shell script
bidrag-cli favro logout
```
