# Android client notices

Empathy Gram is an independent messenger. The Android client in this distribution, including its linked JNI library, is distributed under GNU GPL version 2 or later. See COPYING. Server code remains under the repository's Apache 2.0 LICENSE.

This version incorporates work from [Telegram for Android](https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main), Copyright Nikolai Kudashov and Telegram Android contributors.

- ActionBar/BackDrawable.java, ActionBar/MenuDrawable.java and Components/CubicBezierInterpolator.java were adapted on 2027-01-01. The package, density, theme blending and path helpers changed to remove dependencies on Telegram account state.
- res/raw/default_pattern.svg and the drawable resources send_plane_24, outline_saved_24, outline_header_search and outline_attach_camera_24 are from that revision.
- The Empathy Gram launcher icon and its messaging service are independent. This app does not use Telegram's network.

The source for this build, including the modified classes and build scripts, is distributed with the corresponding release tag.

## Android 0.5
Ported on 2027-01-01 from the same GPL source revision listed above.

- org/telegram/ui/MainTabsLayout.java supplies the tab measurement, width interpolation, selector drawing and spring animation. The layout now uses Android ViewGroup in place of Telegram's animation framework.
- Components/glass/GlassTabView.java supplies label measurement and icon sizing. The Lottie runtime and local profile replace Telegram-specific image and account classes.
- ActionBar/MessageDrawable.java supplies the message bubble path. Components/Switch.java is adapted as TelegramSwitch with local colors and Android ripple.
- res/raw/tab_chats.json, tab_settings.json, tab_contacts.json and tab_calls.json are the original Telegram resources.
- Lottie Android by Airbnb and AndroidX libraries are distributed under Apache-2.0. The backend, conversation data binding, key storage, sign-in, and resource translations are maintained by this project.

## Android 0.7
Adapted 2027-01-01 from the same Telegram Android revision (13.5.0), under GPL-2.0-or-later.
- SettingsActivity.SettingCell with its gradient background, IconBackgroundColors, LayoutHelper, OutlineTextContainerView, SimpleFloatPropertyCompat, CombinedDrawable and the input/layout of FragmentSearchField are ported to the local package. The theme, text, search data and account actions are supplied by Empathy Gram. Dialog rows use DialogCell's two-line dimensions. FilterTabsView and DialogStoriesCell provided the reference for folder and collapsed story layout.
- Vector and WebP resources from res/drawable and res/drawable-xxhdpi: settings_account, settings_chat, settings_privacy, settings_sounds, settings_data, settings_folders, settings_devices, settings_power, settings_language, filled_fab_compose_32, outline_search_1_24, input_mic, msg_input_attach2, input_smile, input_done, miniplayer_close, ic_ab_other, msg_calls, msg_videocall, msg_notifications, msg_contact, msg_groups, msg_channel, msg_leave, msg_archive, msg_pin, msg_secret, msg_gallery, msg_copy, msg_forward, msg_bot, msg_settings, msg_edit, msg_download, filled_premium_camera, msg_check_s, msg_halfcheck.
- Account, storage, notifications, profile, contact and chat actions operate on Empathy Gram's own service. Telegram network, accounts and branding are not included. This is not a full build of Telegram.
