# Hey Notes
Offline Android voice notes. Say "hey notes", speak your note. It is transcribed on the phone and filed by category. Optionally, add a Gemini API key in the app: the note text (never audio) is then sent to Google for a better category and a title.

## Build
Push to GitHub, open the Actions tab, then download the `hey-notes-apk` artifact.

## Known limits
- English (Indian) model only.
- A pause ends the note.
- The full recognizer runs all the time, which costs battery.
- Start listening from the app after each reboot.
- Categories come from keyword rules in `Domain.kt`.

## Roadmap
Dedicated wake word engine, edit and search, optional Go + SQL Server sync.
