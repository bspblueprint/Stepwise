# StepWise

An offline-first Android app for step tracking, calorie-deficit tracking and weight-loss motivation.
Kotlin, Jetpack Compose (Material 3), Hilt, Room, DataStore, WorkManager, Health Connect and Glance.

## Build the APK

### With GitHub Actions (no computer needed)

1. Create a new **private** GitHub repository and upload everything in this folder (keep the folder structure, including `.github/` and `gradle/`).
2. Open the repo's **Actions** tab. The **Build StepWise APK** workflow runs on every push to `main`, or you can start it with **Run workflow**.
3. When the run finishes (about 6–10 minutes), open it and download **StepWise-debug-apk** under *Artifacts*. Unzip it and install `app-debug.apk` on your phone (allow "Install unknown apps" for your browser or file manager).

The workflow runs the unit tests first, then builds the debug APK.

### With Android Studio

Open the folder in Android Studio (Ladybug or newer), let Gradle sync, and press **Run**. JDK 17 is required.

## First run

1. **Enter your name** (no phone number needed). You can turn on the lock with fingerprint or pattern here. Everyone who uses the phone gets their own account and their own logs.
2. Onboarding asks for birth year, sex, height and weight, then your goal weight and pace, and shows your starting plan.
3. **Connect Health Connect.** On Android 14 and newer (including the Pixel 9a) Health Connect is built into the system. On Android 9–13 it is a Play Store app.
4. If today's steps stay at 0 after a walk, Health Connect isn't recording your phone's steps. Turn on **Profile → Phone step counter (backup)**.
5. Long-press your home screen → **Widgets** → **StepWise** to add the widgets (see below).

## Widgets

| Widget | Size | Shows |
| --- | --- | --- |
| StepWise today | 3×2 | iPhone-style rings for steps, active calories and water, with today's numbers and targets, plus +250 ml |
| StepWise steps ring | 2×2 | Red steps ring with today's steps and the day's target in the middle |
| StepWise water | 3×2 (resizable) | Animated Droppy scenes with **Drank ✓ / Skip** (see below). Otherwise a filling glass, a **drunk vs planned** bar and one **+250 ml** button |

**Instant updates:** every widget watches your data live while it's on screen, so a tap on **+250 ml** (or logging water in the app) redraws it straight away. The widget you tapped redraws first, then the others. After a +250 ml tap the glass **shakes**, the water sloshes and rises to the new level with a splash and a floating "+250 ml", then it settles.

**Drunk vs planned bar:** the bright part is what you've drunk, the soft part behind it is what the plan says you should have had by now, and the white tick marks that point. Underneath: "Drunk 0.5 L · Planned 1.0 L" and "500 ml behind plan", "On track" or "250 ml ahead of plan". The same bar is on the Today screen's water card.

The water widget lays itself out for its exact size: on a short widget the scene sits on the left with the words and buttons beside it; stretch it taller and the scene grows to fill the top. Scenes are 6-frame animations played by a ViewFlipper (allowed in home-screen widgets) and only run while something is happening.

| Moment | Scenes (each reminder or thank-you picks a different one) |
| --- | --- |
| Reminder due ("Did you drink a glass?") | **Knock knock**: stuck in an empty glass, knocking on the wall · **DRINK ME! sign**, wobbling · **Ringing alarm clock**, shaking · **Pouring bottle** filling a glass while Droppy cheers |
| 1st skip | **Fainting**: spiral eyes, stars circling |
| 2nd skip | **Raisin**: wrinkly and purple, heat waves, a tiny "help" flag |
| 3rd skip | **Desert**: melting in the sun, tumbleweed rolling past a cactus |
| You drank | **Party** with confetti · **Surfing** a wave in sunglasses · **Swimming** in a full glass with bubbles |

## Water reminders: the day plan

Turn them on during setup, from the Today screen, or in **Reminders & voice** (open it from Today → water card → Settings, Rewards, or Profile). The default **Day plan** follows about 16 waking hours:

| Time | Reminder |
| --- | --- |
| Wake-up (6:10 / 6:40 / 7:10, depending on your wake time) | 2 glasses (500 ml) |
| Morning: 8, 9, 10, 11 am | 1 glass each hour |
| Afternoon: 12:30, 1:45, 3:00, 4:15 pm | 1 glass every ~1¼ hours |
| Evening: 5:30, 7:00 pm | 2 glasses |
| Night: 8:30 pm | Just a few sips. No reminders after this, so you sleep through the night |

About 3.1 L a day. You can switch to **Every few hours** (1, 1½ or 2 h between set hours) instead.

**How each reminder works**
1. At the planned time three things happen together: a notification asks **"Did you drink a glass?"**, the water widget starts animating, and the **voice alarm** reads the message out loud. The notification shows exactly the words that are spoken, with Droppy's picture, and stays until you answer (up to 20 minutes).
2. Tap **Drank it ✓** (notification, widget, pop-up or Today screen) to log the planned amount; Droppy jumps for joy with confetti.
3. Tap **Skip**, or don't answer for 20 minutes, and Droppy gets more dramatic each time: **fainting** with spiral eyes (1st skip), **a wrinkly raisin** (2nd), then **melting in the desert** next to a cactus (3rd). You also get one funny voice nag. It stops as soon as you log any water.
4. **Snooze 15 min** brings the same reminder back later.

Reminders are skipped if you've already reached your water goal or drank in the last 30 minutes. On Android 12+, tap **Allow exact alarms** for on-the-minute timing.

## Your own voice message

In **Reminders & voice → Voice alarm** there are two text editors:

- **When it's time to drink**: e.g. `Hey {name}! It's {time}. Time for {amount} of water. Did you drink it?`
- **When you skip**: e.g. `{name}, you skipped your water! Please drink {amount} now.`

Tap a chip to insert `{name}`, `{amount}` (a glass / 2 glasses / a few sips), `{ml}`, `{time}` or `{reminder}` at the cursor. A live preview shows exactly what Droppy will say, **Play** speaks it, and the text saves automatically. Leave a box empty to use Droppy's funny rotating lines. Speed and pitch sliders tune the voice. The voice plays at alarm volume and stays quiet on silent, vibrate or Do Not Disturb (the screen tells you when that's the case).

Logging water anywhere shows **Undo** for a few seconds, and buttons give a small vibration.

## Accounts and app lock

- Accounts are just a name, stored only on this phone. No phone number, no server.
- Each account has its own database and settings file, so logs are stored per user.
- The lock uses Android's BiometricPrompt: fingerprint or face, with your pattern, PIN or password as a fallback. It asks when the app opens and after it's been in the background for more than a minute.
- **Profile → Account** has the lock switch, Switch user / sign out, and Delete this user.

## What's in this version

| Area | Included |
| --- | --- |
| Steps | Daily steps, distance, estimated active minutes, hourly chart. Health Connect aggregates (deduplicated across phone and watch) plus an optional low-power phone sensor fallback. The larger of the two is shown, never the sum. |
| Calories | Mifflin-St Jeor BMR, baseline burn (BMR × 1.2), net walking calories (MET − 1), watch calories when Health Connect has them, quick food log, daily deficit |
| Goals | Starting step goal from activity level, adaptive goal every Monday, safe deficit caps (300–750 kcal, ≤1% body weight a week), intake floor, minimum healthy goal weight |
| Motivation | Goal streak with one forgiven miss a week, XP and levels, 12 badges, banner messages, nudges (close to goal, streak at risk, move reminder), at most 3 a day, inside active hours, never during Do Not Disturb |
| Progress | Week / month / 3-month charts for steps, calories, weight (7-day moving average) and water, with insights |
| Look and feel | iPhone-style gradient activity rings that grow on open, counting numbers, confetti and a pulsing ring when you hit your step goal, an animated water glass with waves, and Droppy, an animated water-drop mascot |
| Other | Water tracker with reminders, three Glance home-screen widgets, Material You dynamic colour, light/dark mode, kg/lb and km/mi, CSV export, delete all data, privacy policy screen for Health Connect |

## Not yet included (Phase 2)

- Writing weight, water and food back to Health Connect (this version is read-only)
- PDF report, encrypted backup, Wear OS app, barcode food scanning, weekly challenges, before/after photos
- Background Health Connect reads while the app is closed (needs the newer `READ_HEALTH_DATA_IN_BACKGROUND` permission). Syncing happens when you open the app, and the phone-sensor fallback counts in the background.

## Project layout

```
app/src/main/java/com/stepwise/app/
├── domain/        CalorieEngine, GoalEngine, MotivationEngine, Units (pure Kotlin, unit-tested)
├── data/
│   ├── account/   Local accounts (name only)
│   ├── db/        Room entities, DAOs, per-user database
│   ├── settings/  DataStore settings
│   ├── health/    Health Connect wrapper
│   ├── sensor/    Fallback step-counter service and boot receiver
│   └── StepWiseRepository.kt
├── work/          WorkManager workers (sync, daily maintenance, nudges) and notifications
├── widget/        Glance widget
├── reminder/      Water day plan scheduling, drink/skip/snooze handling, voice alarm (text-to-speech)
├── security/      App lock (BiometricPrompt) and restart on user switch
├── ui/            Compose screens: sign-in, lock, onboarding, dashboard, trends, rewards, profile, Droppy
└── di/            Hilt module
```

## Before publishing to Google Play

- Replace the debug signing config in `app/build.gradle.kts` with your own release key.
- Complete the Health apps declaration, Health Connect permissions declaration and Data safety form in Play Console.
- Host the privacy policy (text is in `PermissionsRationaleActivity.kt`) at a public URL and link it from the store listing.

Calorie and goal numbers are estimates for general wellness, not medical advice.

## Step count accuracy (fix)
- **Health Connect is the source of truth.** If Health Connect / Google Health has steps for a day, StepWise shows exactly that number (and its distance and calories). The phone's own step sensor is only a backup for days with no Health Connect data.
- The backup sensor can no longer inflate numbers: phone restarts and out-of-order readings never add the raw counter, and no reading can add more steps than a person could walk in that time.
- On first launch after updating, StepWise cleans up any wrong step data saved by older versions, and removes badges that were unlocked only because of those wrong numbers.

## Live workouts (walk or cycle)
New **Workout** tab (also a shortcut card on Today).
- **Pick an activity:** 🚶 Walk or 🚴 Cycle.
- **Pick a target:** **Time** (recommended, default 60 min), **Steps** (walks only), or **Distance** (GPS). Time is the default because it works the same for walking and cycling, and cycling produces almost no steps.
- **Start** → live tracking from the first second:
  - Big ring with the clock, % of target and "about N min to go".
  - Walk: steps (counted per step), distance, pace, active kcal.
  - Cycle: current speed, average speed, distance, active kcal.
  - Pause / Resume / Finish (paused time and movement aren't counted).
- **Lock screen:** an ongoing notification with a ticking timer, progress bar and Pause / Finish buttons. It keeps tracking with the screen off.
- **Voice coach** (on/off): speaks at 25%, 50%, 75% and on reaching the target, with a vibration.
- **Saved history:** recent sessions, a 7-day summary and a day streak. Sessions under 1 minute are not saved.
- **Permissions asked when you press Start:** Location (distance and speed), Physical activity (steps), Notifications.
- **Data:** stored in the per-user database (version 2; existing data is kept by a migration).

### Live tracking fix: numbers never jump backwards
- **Walking distance** = the larger of GPS and steps × stride, so it no longer drops when GPS takes over after warming up.
- **Calories** are added second by second from the last ~10 s of pace. Standing still adds nothing, and the total never goes down.
- **Your real weight and stride load before tracking starts**, so nothing shifts in the first second.
- **Speed** comes straight from the GPS chip's Doppler reading, and drops to 0 after 8 s without movement.
- **The Today step count** shows the larger of Health Connect and the phone's live count, so it doesn't drop while Health Connect catches up. During a walk the Today ring updates live.
- **If Android stops the app mid-walk,** progress is kept (saved every 5 s). Opening the app, or pressing Start, carries on from the same session instead of starting from zero.
