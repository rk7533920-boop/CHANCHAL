# CHANCHAL
Drop the phone, press the power button 5 times, or press SOS: 30 s countdown, then SMS + 8 h Telegram live location.

## Build
1. Upload all files except `build.yml` to a new GitHub repo.
2. Add file > Create new file, name it `.github/workflows/build.yml`, paste the text of `build.yml`, commit.
3. Actions > Build APK > download `chanchal-apk`.

## Telegram
1. Message @BotFather, send /newbot, copy the token.
2. Make a group with the three contacts and the bot.
3. Send `/start@yourbotname` in the group, open https://api.telegram.org/bot<TOKEN>/getUpdates and copy the chat id (starts with -).

## Phone
- Install the APK. If SMS is blocked: Settings > Apps > CHANCHAL > menu > Allow restricted settings.
- Enter 10-digit Indian mobile numbers and a duress PIN. Allow all permissions.
- Set app battery use to Unrestricted and choose a default SIM for SMS.
- Choose "Allow all the time" for location. Protection then returns after a restart, once unlocked.
- Uninstall the old v1.4 once before installing 2.0. Later builds update in place.
- Keep the GitHub repo private: it holds the signing key.

Never commit the token or phone numbers.

## v1.1
- Set a duress PIN. It looks like cancel/turn off but alerts silently. Real PIN + "Turn off", "Turn on" or "Save and turn on" ends it.
- Keep her out of the Telegram group. Sent SMS still show in her messaging app.
