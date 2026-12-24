# TypeGenius AI — Privacy Policy (summary)

TypeGenius AI is a keyboard. Keyboards see everything you type, so the
default is: **nothing leaves your phone unless you explicitly ask for it.**

## What we never do

- Never send keystrokes, passwords, or typed text to any server as you type.
- Never collect data in password fields, or in fields Android marks
  `TYPE_TEXT_FLAG_NO_SUGGESTIONS` / `noPersonalizedLearning`: in those fields
  AI actions, suggestion learning, recent-word learning and clipboard capture
  are disabled in the keyboard itself.
- Never upload clipboard contents automatically. Clipboard history is stored
  only on this device (max 20 items) and can be deleted any time:
  **TypeGenius app → Settings → Clipboard → Clear clipboard history**.
- Never log your messages, clipboard, or API credentials. No analytics, no ads.
- Never hardcode AI providers or keys in the app. There are no built-in keys
  to leak.

## What happens when you use AI Magic

Only when you tap an AI Magic action button:

1. The keyboard takes your current text selection (or the current line).
2. That text, and only that text, is sent over HTTPS to the AI Key Hub
   gateway (`POST /functions/v1/ai-chat`) using the Connected App
   credentials baked into this build at compile time (App ID `typegenius`;
   token injected from a CI secret — it is not entered in Settings).
3. The result is shown as a preview. Nothing in your text field changes
   until you tap **Insert**. **Copy**, **Retry** and **Undo** are separate
   explicit actions.

The build-time App token is embedded in the app binary (like any
client-side API token it can be extracted from the APK, so the hub scopes
the Connected App with a daily quota). It is never committed to git,
never entered or stored via Settings, and never written to logs.
AI Key Hub's operator (you, if you self-host it) handles that text under the
hub's own policies for the providers you configured there.

## Voice typing

Voice typing uses Android's built-in speech recogniser
(`android.speech.SpeechRecognizer`). Microphone permission is requested only
when you tap the mic key or the button in Settings → Voice typing, with an
explanation. Audio handling after that follows your device maker's speech
service settings (typically Google's). While the voice panel is open the keyboard keeps listening (preferring
Google's speech service when installed, which may process audio online); it
stops when you pause it, leave the panel or hide the keyboard. If Google Voice Typing is enabled on the device, the mic key switches to that
keyboard and Google's privacy terms apply to what you dictate. Voice typing works independently of
AI Key Hub.

## Local data on this device

- Settings (language, theme, height, AI config): app-private storage.
- Recently used words / emojis (for suggestions): app-private storage,
  never from sensitive fields, cleared when you clear app data / uninstall.
- AI usage counters: a count and last model name only — never message text.

## Your controls

- Turn off suggestions, autocorrect, number row, haptics, sound or clipboard
  history in Settings → Typing / Clipboard.
- Clear clipboard history any time (Settings → Clipboard).
- AI credentials are build-time configuration, not app data: they are
  rotated by issuing a new build with a new token (hub-side), not from
  Settings.
- Uninstalling the app removes all local data above.

## Contact

Maintained by Keshab Studios (`com.keshabstudios.typegenius`).
Questions: see the repository's main README / issues.

## Spelling check

Tapping the অ✓ key sends the selected text (or up to 2000 characters before
the cursor) to your AI Key Hub. Nothing is sent without that tap, and it is off
in password fields.

## AI Magic

An AI action sends the selected text, or up to 2000 characters before the
cursor, only when you tap it. "3 Replies" on an empty field uses the message you
copied (not in incognito mode).
