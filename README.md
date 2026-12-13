# Mätprotokoll för ventilation

Windows, Linux och macOS använder Flask. Android har en egen app. Datorversionen använder Flask i webbläsaren, RapidOCR/onnxruntime, PyMuPDF, Pillow och openpyxl. Låsta versioner i `requirements.txt`.

**Gränssnittsspråk: svenska.** Publikt repo: https://github.com/adisu97/ventilation-matprotokoll-app

## Vad programmet gör

1. Du namnger Excel-filen.
2. Du laddar upp en eller flera ritnings-PDF:er.
3. Per PDF väljer du **nytt blad i aktuell arbetsbok** eller **ny Excel-fil**.
4. Varje PDF blir ett eget blad, namngivet efter filnamnet (kortas till Excels 31-teckengräns).
5. Ny arbetsbok får förstabladet **Koneet Maskiner** från mallen.
6. Extraherade rader visas i en redigerbar tabell innan du laddar ner `.xlsx`.

Kolumner per blad:

| A | B | C | D | E–G | H | I | J | K–M |
|---|---|---|---|-----|---|---|---|-----|
| Huonetila / Utrymme | Frånluftsdon | Storlek | Behov (l/s) | tomma (mätta värden) | Tilluftsdon | Storlek | Behov | tomma |

Frånluft och tilluft i **samma rum** hamnar på samma rad. **Extra don** i rummet ger nya rader med **tom kolumn A**.

Kända don (lagras lowercase: `kso`, `dykh`, `clik`, …):

- **Tilluft (H):** DYKH, CLIK, KTS, EAGLE, PELICAN, HFK
- **Frånluft (B):** KSO, DYKH, CLIK, ALG, HFK, PRA, HUK / HU

Tecken på luftmängd i etiketten (`+40` tilluft, `-20` frånluft) väger tyngre än listan när produkten kan vara båda.

## Windows-dator (ingen installation, inget admin-lösenord)

1. Öppna **Releases**: https://github.com/adisu97/ventilation-matprotokoll-app/releases
2. Ladda ner `matprotokoll-windows.zip`.
3. Packa upp **hela mappen** (t.ex. på Skrivbordet eller i Nedladdningar).
4. Dubbelklicka på `matprotokoll.exe`. Webbläsaren öppnas på http://127.0.0.1:8501

**SmartScreen** kan visa "Windows skyddade din dator" (osignerad fil). Välj **Mer information → Kör ändå**. Inget administratörslösenord behövs. Programmet lägger inget i Program Files.

Andra enheter på samma wifi (Android-surfplatta, **iPad**): stäng programmet, öppna Kommandotolken i mappen och kör `matprotokoll.exe --lan`. Adressen till datorn skrivs ut, t.ex. `http://192.168.1.12:8501`. iPad kan inte köra programmet lokalt — bara öppna den adressen i Safari.

## Linux/macOS med Python (utveckling)

Python 3.12. Samma `requirements.txt` som i ZIP:en.

```bash
git clone https://github.com/adisu97/ventilation-matprotokoll-app.git
cd ventilation-matprotokoll-app
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
python -m matprotokoll.webapp
```

`--lan` lyssnar på hela wifit. `--quality fast` är samma RapidOCR med färre rutor.

## Android-app (APK, på telefonen)

[Ladda ner Mätprotokoll 1.28](https://github.com/adisu9751/ventilation-matprotokoll-app/releases/download/v1.28/matprotokoll-1.28.apk)

Under arbetet är Avbryt sökning röd. En förgrundstjänst håller processorn vaken i upp till en timme per körning även vid skärmlås. Tillåt aviseringar om du vill få besked när filen är klar. Öppna Excel-fil sparar och öppnar resultatet i en installerad Excel-kompatibel app. Don med osäker storlek tas med efter att du fyllt i storleken och öppnat den uppdaterade filen.

Tidigare version 1.25 för 64-bitarstelefoner, till exempel Galaxy A52: https://github.com/adisu97/ventilation-matprotokoll-app/releases/download/app-apk-22/ventapp-arm64.apk

Tidigare version 1.25 med både 32- och 64-bitars: https://github.com/adisu97/ventilation-matprotokoll-app/releases/download/app-apk-22/ventapp.apk

Paket-id är `fi.nyja.ventapp`, version 1.28 (versionCode 28, targetSdk 35) för båda filerna, samma nyckel. `2x`, `2 x`, `2X` och `2×` före namnet eller före storleken ger lika många rader. Behovet på etiketten är summan för alla don och delas jämnt. `2x` och `+54` blir två rader med 27. `3x` och `+50` blir 16,7 på varje rad, så totalsumman kan bli 50,1. Android-bladet skriver rumsnummer och rumsnamn i samma cell, till exempel E116 Trappa. Frånluft börjar i kolumn B och tilluft i kolumn H. Fler don i samma rum lämnar rumscellen tom. Överst på skärmen står versionsnumret och en kugghjulsknapp för språk (svenska eller finska) och återställning. Välj en ritning och tryck på Starta avläsning. Filnamn och donformat är valfria. Avbryt sökning stoppar ett pågående jobb. När resultatet är klart kan du granska eventuella osäkra storlekar eller spara Excel-filen. Rumsökningen är den breda sökningen: nummer, namn i närheten, yta hoppas över. Kameraknappen är borta. Bilder väljs från lagringen. En rättning av storlek, eller Anmäl ett fel, sparas på telefonen och används nästa gång samma råtext kommer igen. Knappen Ventilnamn visar donen som avläsningen söker efter. Om appen kraschar vid start visas en felskärm med knappen Kopiera, och texten sparas som `ventapp-crashlog.txt` i Nedladdningar. **Avinstallera den gamla appen en gång** om telefonen har en test-APK äldre än versionCode 5. Från versionCode 5 kan version 28 installeras ovanpå. Don med oklar storlek frågas innan de skrivs in. Donformat är valfritt. Skriv exempelvis ZETA eller ZETA 125 +27. För nya namn behövs ett tecken vid flödet på ritningen så att riktningen kan bestämmas. Appen provar exemplet först och fortsätter med vanliga don på samma ritning. Fritext som inte kan tolkas blockerar aldrig avläsningen.

Om nedladdningen avbryts, prova först de här slumpfilerna (ingen app, bara data) för att se vilken storlek telefonen klarar: [5 MiB](https://github.com/adisu97/ventilation-matprotokoll-app/releases/download/dl-test-1/test-5mb.bin), [10 MiB](https://github.com/adisu97/ventilation-matprotokoll-app/releases/download/dl-test-1/test-10mb.bin), [20 MiB](https://github.com/adisu97/ventilation-matprotokoll-app/releases/download/dl-test-1/test-20mb.bin).

Nyckeln `android-app/signing/ventapp-sideload.keystore` är en **publik engångsnyckel** med lösenordet `ventapp-sideload` i repot. Den finns bara så att sideload-uppdateringar har samma signatur (v1 för Android 5–6 och v2). Den är inte en produktionsnyckel och ska inte användas till något annat.

## Tester

En syntetisk mini-ritning finns i `tests/fixtures/mini_ritning.pdf` (inga kunddata). Mallen för nya Excel-filer är `templates/matprotokoll_grund.xlsx`.

```bash
python -m pytest -q
```

```bash
python -m matprotokoll.webapp --extract tests/fixtures/mini_ritning.pdf --xlsx-out /tmp/mini.xlsx --quality fast
```

## OCR-begränsningar (viktigt)

Donetiketter på AutoCAD-plot är **ofta inte** markerbar PDF-text utan outlined/vektortext. Programmet:

1. Läser **rumsnummer och rumsnamn** ur PDF-textlagret när det finns (t.ex. `E125` + `WC`).
2. Renderar sidan **ruta för ruta** och kör **RapidOCR** (samma onnxruntime på dator, Windows-ZIP och Android).
3. Godkänner **bara** träffar mot listan ovan. Inga don hittas på – inga rader hittas på.

Det som ofta fungerar: `KSO-125-C`, `KTS-160-0-C`, `2xKTS-125-0-C`, `2xEAGLE CRa 200-600` plus luftmängd `+56` / `-40` under strecket.

Det som kan bli fel:

- Suddiga, mycket små eller kraftigt roterade etiketter
- OCR-förväxling `O`/`0` (hanteras för KSO/KTS, men inte alltid)
- Fel rum om donet ligger långt från rumsnumret
- Kanaltext (`SP1-Ø315`, `CIRCO`, `YLÖS`) som **inte** ska bli don – filtreras bort
- Behov (l/s) lämnas tomt om etiketten inte visar ett tydligt flöde

Granska alltid förhandsvisningen innan du sparar.

## Projektstruktur

```
app.py                         Startar Flask (samma UI överallt)
matprotokoll/webapp.py         Webbgränssnitt
packaging/matprotokoll.spec    PyInstaller onedir (Windows)
requirements.txt               Låsta versioner (alla plattformar)
templates/matprotokoll_grund.xlsx
tests/fixtures/mini_ritning.pdf
.github/workflows/ci.yml       Tester + Windows-ZIP
```
