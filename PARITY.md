# Desktop parity: status

Compared against desktop RustCord's README and source. "Missing" means not found on Android; some
items were checked only by searching the code, so verify before planning work on them.

## Unreleased
- Profile: Main, Board and Activity tabs (Activity shows live activity only)
- Plugins:  ShowTimeoutDuration (from live events only)
- Plugins: ServerDetails, ForceOwnerCrown, StaffTag (server-wide permissions only)
- Server folders are imported from Discord (read-only)
- TypingTweaks (partial): avatars and role colours in the typing indicator
- BetterFolders (partial): one open folder at a time, icon previews and badges on closed folders
- RelationshipNotifier (partial): notice when you lose access to a server while connected

## Fixed in 1.34.1
- Lists refresh after a reconnect that could not resume
- DM previews and order survive reloads, edits and deletes
- Folder and status changes made elsewhere are picked up
- Results from a previous account are ignored after switching

## Added in 1.34.0
- Profile editor preview with status bubble; server tag picker
- Bio limit is 300 characters

## Added in 1.33.0
- Lottie stickers animate
- Profile editor loads your bio, pronouns and custom status
- Server tag on profiles; status dot and mention count in the chat header

## Added in 1.32.0
- Search button in the DM header row
- Server tags, avatar decorations and nameplates in the DM list
- Floating user card with notifications button; 1K+ mention badges

## Added in 1.31.0
- DM status dots, games and Active Now cards
- Add Friends and new group buttons
- Server rail follows Discord's order, with square icons

## Added in 1.30.0
- DM list sorted by latest message (pinned first), with age and live previews
- Files and text attachments can be downloaded

## Added in 1.29.0
- hCaptcha prompt when creating a server
- Remove a mention from the Inbox

## Added in 1.28.0
- Create a server (Add Server → Create)
- Long-press a group DM to pin it, leave it, or leave silently

## Added in 1.27.0 (UI)
- Full-screen Discover with server cards
- Own profile from the user bar, with status, Edit Profile and Member Since
- Simpler Settings rows

## Added in 1.26.0
- Tap a reply preview to jump to the original message
- Load newer messages while reading older history
- Reminder notifications open the exact message
- Settings → My Account lists signed-in devices

## Added in 1.25.0
- Mark Unread
- Jump to the exact message from search, pins and Inbox
- Server tools: list, upload and delete emoji

## Added in 1.24.0
- Search filters: From, In, Date, Has, Pinned, Oldest first
- Profiles: private user notes, mutual friends and mutual servers

## Fixed in 1.23.1
- Inbox unread count now matches the list; muted channels and servers are left out
- Channels read on another device are cleared on the phone

## Added in 1.23.0
- Remind Me on messages, with notification and an Inbox Reminders tab
- MessageLogger keeps up to 20 earlier versions of an edited message (in memory)
- Mark All Read now tells Discord, for channels whose newest message ID is known

## Added in 1.22.0 (UI)
- Animated server rail: circle to squircle, unread pill, mention badges (unread state only for
  servers whose channels have been loaded)
- Channel list unread nubs and mention badges, larger rows
- Channel header with icon or avatar and member chevron
- Larger message type and avatars, curved reply line
- Wrapping reaction pills with rolling counts and an add button
- Animated typing dots, message loading skeleton, status-shaped presence badge
- Pill composer with fewer icons; card-style, scrollable message menu

## Added in 1.21.0
- Code blocks: syntax highlighting and `ansi` colours
- Markdown: bullet lists, `>>>`, `***bold italic***`, `_italic_`, nested styles, escapes, `<url>`,
  role and slash-command mentions, large Unicode-emoji-only messages
- Received spoiler attachments are now hidden until tapped
- Image grid for multi-image messages; text/code file preview with copy
- Swipe left to reply; haptic on long press
- "Leaving RustCord" prompt for outside links
- Plugins: TextReplace, SendTimestamps, ReplyTimestamp, CopyAttachmentLinks, ReverseImageSearch,
  AlwaysTrust, NoMosaic

## Still missing
Needs Rust core / JNI work:
- Data needed by plugins:  
   MessageLatency, BetterNsfwTag, ShowHiddenChannels

Kotlin only:
- Vencord/BetterDiscord themes and QuickCSS
- App languages (only English string resources)
- CustomRPC, MusicRichPresence, RelationshipNotifier (friends, offline changes), writing folder changes back to Discord

Desktop-only by nature: tray, global keybinds, game overlay, autostart, window themes.
