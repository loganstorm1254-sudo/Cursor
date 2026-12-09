# Isaac on Echo Show (no hardware)

Skip the ESP32 for now. Run Isaac’s **glowing cyan eyes** on every
**Echo Show** signed into your Amazon account via a custom Alexa skill.

```
Alexa, open Isaac
```

Screen devices render two solid discs (APL). Speaker-only Echos get the
voice reply only — no eyes (no display).

## What you get

| Device | Result |
|--------|--------|
| Echo Show 5 / 8 / 10 / 15, Spot | Full-screen charcoal + cyan eyes + shimmer |
| Echo Dot / Pop / Studio (no screen) | Voice only (“I am Isaac…”) |
| All devices on **same Amazon account** | Same skill — enable once, available everywhere |

Personal / development use only. Do **not** publish to the Alexa Skill
Store (Orville / Isaac are copyrighted).

## Fast path — Alexa-hosted skill (recommended)

No separate AWS account. Takes about 10 minutes.

1. Open [Alexa Developer Console](https://developer.amazon.com/alexa/console/ask)
   and sign in with the **same Amazon account** your Echos use.
2. **Create Skill** → name `Isaac` → primary locale **English (UK)**
   (add US if you want) → type **Custom** → hosting **Alexa-hosted (Node.js)**
   → template **Start from Scratch**.
3. **Build → Interfaces** → enable **Alexa Presentation Language** → Save.
4. **Build → Invocations → Skill Invocation Name** → `isaac` → Save.
5. **Build → Intents**  
   - Add intent `AskIsaacIntent`  
   - Add slot `query` type `AMAZON.SearchQuery`  
   - Paste sample utterances from
     `skill-package/interactionModels/custom/en-GB.json`  
   - Or: **JSON Editor** → paste that whole file → Save Model → **Build Model**.
6. **Code** tab → replace `lambda/index.js` with this repo’s
   `alexa/lambda/index.js`.  
   Add folder `apl/` and upload `alexa/lambda/apl/eyes.json`
   (or paste the file into the console file tree).  
   Ensure `package.json` lists `ask-sdk-core` (Alexa-hosted already does).
7. **Save** → **Deploy**.
8. **Test** tab → skill testing **Development**.  
   Type `open isaac`. On an Echo Show, also say it out loud.

Development skills show up on **all Echo devices** linked to that Amazon
account within a few minutes. No need to install per device.

### Invoke

- “Alexa, open Isaac”
- “Alexa, ask Isaac what is the ship status”
- “Alexa, open Isaac” → then ask anything

## Browser preview (no Alexa yet)

Open `alexa/preview/eyes.html` in Chrome to see the same eye look while
you set up the skill.

```bash
# from repo root
xdg-open IsaacHead/alexa/preview/eyes.html   # Linux
# or just double-click the file
```

## Repo files

```
alexa/
  README.md                 ← this file
  preview/eyes.html         ← local eye preview
  lambda/
    index.js                ← skill logic
    package.json
    apl/eyes.json           ← Echo Show layout + shimmer
  skill-package/
    skill.json
    interactionModels/custom/en-GB.json
    interactionModels/custom/en-US.json
```

## Limits (honest)

- You cannot sideload a random app on Echo Show like a phone. Alexa skills
  (APL) are the supported screen path.
- Soft “wallpaper forever” isn’t available for custom skills without keeping
  the skill session / using a widget — phase 1 keeps eyes up while the skill
  is open (`idleTimeout` 5 minutes in the APL doc).
- Flat Isaac voice: Alexa’s default TTS. Custom Mark Jackson–like voice
  needs a later Polly/neural voice experiment and still won’t be the actor.

## Next

1. Enable skill → verify eyes on every Show.  
2. Later: richer dialogue, routines (“Alexa, good morning” → open Isaac).  
3. Much later: physical ESP32 head using the same eye art.
