# Glowbox (IPTV plejer)

Besplatan IPTV plejer za Android telefon i Android TV. Aplikacija ne sadrži nikakav
sadržaj: korisnik dodaje sopstvene liste (M3U ili Xtream Codes nalog).

**Stanje:** liste (M3U link, M3U fajl, Xtream Codes), kanali uživo na telefonu i TV-u, favoriti,
pretraga, TV vodič (EPG), arhiva, filmovi i serije sa nastavkom gledanja, Trakt, PIN na kategorijama,
multi-view, slanje na TV (Chromecast ili ova aplikacija na TV-u) i snimanje kanala. Sledi prvo
zvanično izdanje (Faza 8 u planu).

- [PLAN.md](PLAN.md): detaljan plan, faze i odluke
- [CLAUDE.md](CLAUDE.md): pravila za rad kroz Claude Code

## Preuzimanje

Iz istog koda nastaju dve aplikacije:

- **Glowbox** (paket `com.bane23.iptvplayer`): zvanična izdanja, samo preko **Google Play**-a. Ažurira je
  Play, pa u njoj nema ažuriranja iz aplikacije ni dozvola za instaliranje paketa.
- **Glowbox Dev** (paket `com.bane23.iptvplayer.dev`, ikonica sa oznakom DEV): test verzija posle
  svakog spajanja u `main`. Sama se ažurira sa GitHub-a (Podešavanja, „Proveri ažuriranje”).

Dve aplikacije stoje na uređaju jedna pored druge i ne dele podatke: liste i podešavanja se prenose
izvozom i uvozom podešavanja. Cast Connect (otvaranje aplikacije na TV-u preko casta) radi samo sa
verzijom sa Play-a.

**Glowbox Dev**, uvek poslednji build sa `main`-a:

<https://github.com/mcbane23/apps/releases/download/glowbox-dev/glowbox-dev.apk>

Isti APK je i na <https://github.com/mcbane23/iptv-player/releases/download/dev-latest/iptv-player-debug.apk>.
Grane ne objavljuju APK, samo proveravaju build i testove. Dev build sa `main`-a potpisan je našim
ključem (CI ga čita iz GitHub Secrets), pa se instalira preko ranijih dev buildova.

Buildovi pre Glowbox Dev (do 1.0.27) imali su paket zvanične verzije i kanal `iptv-player-dev` /
`iptv-player`. Ti kanali se više ne menjaju, pa takva instalacija ne dobija nova ažuriranja.

## Instalacija

**Telefon:** prebaci APK na telefon, otvori ga i dozvoli instalaciju iz nepoznatih
izvora kad Android to zatraži.

**Android TV / TV box:** najlakše preko ADB-a sa računara u istoj mreži
(na TV-u uključi *Developer options* i *Network/USB debugging*):

```
adb connect <ip-adresa-tv-a>
adb install -r iptv-player-1.0.0.apk
```

Druga mogućnost je aplikacija za prenos fajlova ili USB fleš, pa instalacija preko
fajl menadžera na TV-u. Aplikacija se pojavljuje i u običnom launcher-u telefona
i u Android TV launcher-u.

Bez računara: na TV-u instaliraj aplikaciju „Downloader” iz prodavnice, upiši u nju link ka APK-u
i dozvoli joj instalaciju iz nepoznatih izvora. Poslednji Glowbox Dev je uvek na istoj adresi:

```
https://github.com/mcbane23/apps/releases/download/glowbox-dev/glowbox-dev.apk
```

U Downloader-u je dovoljno upisati kratki kod **`6115126`** (aftv.news/6115126), koji vodi na isti link.

## Novo izdanje

Jednom, pre prvog izdanja, pravi se ključ za potpis. Sačuvaj ga na sigurnom mestu (i kopiju van
računara), zajedno sa lozinkom. Ako se ključ izgubi, nova izdanja više ne mogu da se instaliraju
preko starih.

**Bez alata na računaru (samo pregledač):**

1. U repou, **Settings → Secrets and variables → Actions**, dodaj secret `RELEASE_KEYSTORE_PASSWORD`
   sa lozinkom po izboru (najmanje 8 znakova). Zapiši je.
2. **Actions → Napravi ključ za potpis → Run workflow.**
3. Kad se završi, na dnu stranice preuzmi artifact `kljuc-za-potpis` (briše se posle jednog
   dana). U ZIP-u su `release.jks` (ključ, njega čuvaš) i `RELEASE_KEYSTORE_BASE64.txt`.
4. Ceo sadržaj tekstualnog fajla nalepi u novi secret `RELEASE_KEYSTORE_BASE64`.

**Sa `keytool`-om (dolazi uz JDK):**

```
keytool -genkeypair -v -keystore release.jks -storetype PKCS12 -alias release \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks
```

Zatim dodaj secrets `RELEASE_KEYSTORE_BASE64` (ispis komande `base64`) i `RELEASE_KEYSTORE_PASSWORD`.
Ako ključ nema ime `release` ili ima posebnu lozinku, dodaj i `RELEASE_KEY_ALIAS` i `RELEASE_KEY_PASSWORD`.

Ključ i lozinke nikad ne idu u repo.

Izdanje se pravi samo od sebe: u fajlu `version.txt` promeni se verzija (npr. `1.0.0` u `1.0.1`) i ta
izmena se spoji u `main` kroz pull request. Workflow **Release** tada pokreće testove, pravi AAB sa
uključenim R8, postavlja oznaku `v1.0.1` i kači `glowbox-1.0.1.aab` na izdanje u **Releases**. Taj AAB se
otprema u Google Play Console. Naš ključ je za Play samo ključ za otpremanje; aplikaciju potpisuje Play
svojim ključem. Odmah posle izdanja workflow **Objavi na Play** šalje taj AAB na Play, na traku za interno
testiranje (secret `PLAY_SERVICE_ACCOUNT_JSON`, vidi `.github/workflows/play.yml`); ručno se pokreće sa
tagom postojećeg izdanja. Ako oznaka za tu verziju već postoji, ne radi ništa. Ime verzije je ono iz
`version.txt`, a broj verzije (`versionCode`) je 1 000 000 + broj commitova u `main`-u, isti račun kao
za dev buildove.

Za zvanično izdanje „Šta je novo” se piše ručno (za Play i za opis izdanja), u istom pull requestu koji
menja `version.txt`: fajlovi `novosti/<verzija>.sr.txt` i
`novosti/<verzija>.en.txt` (npr. `novosti/1.0.9.sr.txt`), jedna kratka stavka po redu, pisana za
korisnika. Bez ta dva fajla build na grani pada i izdanje se ne pravi. Glowbox Dev u prozoru za ažuriranje sam
nabraja naslove izmena spojenih u `main` posle instaliranog builda. Naslov je na srpskom, a engleski
prevod je red `EN: ...` u opisu squash commita; izmena bez tog reda prikazuje se na srpskom.

### Slike za Google Play

Workflow **Snimci za Play** (Actions → Snimci za Play → Run workflow) pravi snimke ekrana na emulatoru
telefona i Android TV-a. Debug build dobija listu sa lažnog Xtream servera koji se pokreće samo u CI-ju
(`tools/play-screenshots/demo_server.py`); svi kanali, filmovi, serije i slike su izmišljeni. Koraci
snimanja su u `tools/play-screenshots/phone.steps` i `tv.steps`. Rezultat je `glowbox-play-assets.zip`:
ikona 512, feature graphic, TV baner, opisi na engleskom (`tools/play-screenshots/store/`) i snimci.
Svako novo izdanje ga pokreće samo (posle AAB-a, oko pola sata), pa ZIP stiže u to izdanje.
Ručno: ako se pri pokretanju upiše tag izdanja (npr. `v1.0.28`), ZIP se kači i na to izdanje.

## Build

Lokalni build: `./gradlew assembleDebug` (potreban JDK 17 ili noviji i Android SDK).
