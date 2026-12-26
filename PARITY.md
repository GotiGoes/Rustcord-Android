# Desktop parity: status

Compared against desktop RustCord's README and source. "Missing" means not found on Android; some
items were checked only by searching the code, so verify before planning work on them.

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
- User notes, mutual friends and servers in profiles
- Search filters (the bridge takes only a text query)
- Uploading server emoji; devices/sessions list
- Data needed by plugins: ShowTimeoutDuration, ForceOwnerCrown, StaffTag, ServerDetails,
  PlatformIndicators, MessageLatency, BetterNsfwTag, ShowHiddenChannels

Kotlin only:
- Inbox reminders
- Full MessageLogger edit history (only one original is kept)
- Vencord/BetterDiscord themes and QuickCSS
- App languages (only English string resources)
- CustomRPC, MusicRichPresence, RelationshipNotifier, BetterFolders, TypingTweaks

Desktop-only by nature: tray, global keybinds, game overlay, autostart, window themes.
