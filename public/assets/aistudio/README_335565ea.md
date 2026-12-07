# Mew Chat (PWA)
Private two-person chat. Firebase Realtime Database + Email/Password auth (phone number is used as the login ID).

## One-time Firebase setup (console.firebase.google.com → mew-chat-77db7)
1. Build → Authentication → Sign-in method → enable **Email/Password**.
2. Build → Realtime Database → Rules → paste `database.rules.json` → Publish.
3. Authentication → Settings → Authorized domains → add your EdgeOne domain.

## Deploy on EdgeOne Pages
Upload this folder (or the zip) as a static site. No build command; output dir = root.

## First login
Each person opens the **Sign up** tab once (name, number, password twice). After that, use **Login**. Only the two numbers in `firebase-config.js` can register.


## Photos (ImgBB)
Get a free API key at https://api.imgbb.com and store it in Firebase Realtime Database at `config/imgbbKey` (or in `IMGBB_KEY`). Photos and profile pictures upload there; without a key they are stored in the database. Photos only, no video.
"Delete for me" hides a message for you; "Delete for everyone" removes it from the chat (the file itself stays on ImgBB, which has no delete API).

## AI (Groq)
Store the key in Realtime Database at `config/groqKey`. Tap or hold a text message for Translate / Suggest replies; tap "Show as text" under a voice message. Text or audio is sent to Groq only on tap. If auto-reply with AI is on, the recent chat is also sent to Groq so MewChat AI can understand the context.

## App lock
Settings > App lock sets a 4-digit code stored on this device. It is asked when the app is opened and after leaving it for 30 seconds. It survives logout/login. "Forgot code?" removes it after entering the account password.

## MewChat AI auto reply
Settings > MewChat AI auto reply. It runs on the sender's open app when the owner has been offline for 2 minutes: the saved message at most once per 30 minutes, optional AI answers, 10 auto messages per day.

## Digital profile (v16)
Each person has a private digital profile at `memory/<number>/items` that MewChat AI fills in from that person's own messages (likes, dislikes, wishes, dreams, routine, nicknames, writing style). Only the owner can read or edit it (see `database.rules.json`, **publish the new rules**). A short, non-private summary is copied to `profiles/<number>/card` so the other person's phone can use it for the offline auto-reply. Items marked 🔒 are never copied.
