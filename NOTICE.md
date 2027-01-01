# Android client notices

Empathy Gram is an independent messenger. The Android client in this distribution, including its linked JNI library, is distributed under GNU GPL version 2 or later. See COPYING. Server code remains under the repository's Apache 2.0 LICENSE.

This version incorporates work from [Telegram for Android](https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main), Copyright Nikolai Kudashov and Telegram Android contributors.

- ActionBar/BackDrawable.java, ActionBar/MenuDrawable.java and Components/CubicBezierInterpolator.java were adapted on 2027-01-01. The package, density, theme blending and path helpers changed to remove dependencies on Telegram account state.
- res/raw/default_pattern.svg and the drawable resources send_plane_24, outline_saved_24, outline_header_search and outline_attach_camera_24 are from that revision.
- The Empathy Gram launcher icon and its messaging service are independent. This app does not use Telegram's network.

The source for this build, including the modified classes and build scripts, is distributed with the corresponding release tag.
