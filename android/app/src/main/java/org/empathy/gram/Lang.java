package org.empathy.gram;
import android.content.Context;
import java.util.Locale;
final class Lang {
    static volatile boolean en;
    static void init(Context c){ en=c.getSharedPreferences("vault",0).getBoolean("english",false); }
    static void change(Context c){en=!en;c.getSharedPreferences("vault",0).edit().putBoolean("english",en).apply();}
    static Locale locale(){return en?Locale.ENGLISH:new Locale("fa");}
    static String t(int id){return labels[id][en?1:0];}
    private static final String[][] labels={
        {"اندروید اجرای سرویس را نپذیرفت","Android could not start the service"}, // 0
        {"اعلان خصوصی در پس‌زمینه","Private background alerts"}, // 1
        {"یک سرویس با اعلان ماندگار، بدون باز کردن پیام‌ها، رسیدن پیام یا رویداد تماس را بررسی می‌کند. مصرف باتری و اینترنت بیشتر می‌شود. از خود اعلان هم می‌توانی متوقفش کنی.","A persistent notification checks for messages and calls without reading them. This uses extra battery and data. You can stop it from the notification."}, // 2
        {"لغو","Cancel"}, // 3
        {"فعال کن","Enable"}, // 4
        {"دستگاه‌های متصل  •  ","Linked devices  •  "}, // 5
        {" / ۴"," / 4"}, // 6
        {"اتصال گوشی جدید","Link a new phone"}, // 7
        {"باطل کردن کد اتصال","Cancel pairing code"}, // 8
        {"کد اتصال باطل شد","Pairing code cancelled"}, // 9
        {"  •  اصلی","  •  Primary"}, // 10
        {"  •  این گوشی","  •  This phone"}, // 11
        {"قطع دسترسی این دستگاه","Revoke this device"}, // 12
        {"دسترسی این دستگاه قطع شود؟","Revoke access for this device?"}, // 13
        {"داده‌های قبلاً دریافت‌شده از راه دور پاک نمی‌شوند.","Previously downloaded data will remain on the device."}, // 14
        {"قطع دسترسی","Revoke"}, // 15
        {"فقط برای گوشی خودت","Only use this on your own phone"}, // 16
        {"این کد موقت به همراه رمز حساب، هویت رمزنگاری و مخاطبان فعال را به دستگاه جدید منتقل می‌کند. کد را فقط روی گوشی دوم خودت وارد کن. تاریخچهٔ قبلی منتقل نمی‌شود.","This temporary code and your password transfer your encryption identity and contact keys to another device. Only enter it on your own phone. Existing history stays here."}, // 17
        {"ساخت کد","Create code"}, // 18
        {"کد اتصال • معتبر تا ۵ دقیقه","Pairing code • Valid for 5 minutes"}, // 19
        {"روی گوشی دوم، دامنه و مشخصات همین حساب را وارد کن و «اتصال به حساب موجود» را بزن.","On your other phone, enter the same domain and credentials, then tap Link to existing account."}, // 20
        {"ویرایش نام","Edit name"}, // 21
        {"نام جدید","New name"}, // 22
        {"ذخیره","Save"}, // 23
        {"افزودن عضو","Add member"}, // 24
        {"مخاطبان فعال","Active contacts"}, // 25
        {"مخاطب دیگری برای افزودن نیست","No other contacts to add"}, // 26
        {"حذف برای همه","Delete for everyone"}, // 27
        {"ترک گفتگو","Leave chat"}, // 28
        {"؟","?"}, // 29
        {"نسخه‌های محلی پیام‌ها از گوشی‌های دیگر پاک نمی‌شوند.","Local messages on other phones will remain."}, // 30
        {"تأیید","Confirm"}, // 31
        {"اعضا","Members"}, // 32
        {"نمایش مخاطب","View contact"}, // 33
        {"لغو مدیریت","Dismiss admin"}, // 34
        {"ارتقا به مدیر","Promote to admin"}, // 35
        {"اجازهٔ ارسال","Allow messages"}, // 36
        {"ممنوعیت ارسال","Restrict messages"}, // 37
        {"حذف عضو","Remove member"}, // 38
        {"حذف ","Remove "}, // 39
        {"حذف","Delete"}, // 40
        {"برای ورود، مشخصات دریافتی از مدیر را وارد کن.","Enter the sign-in details provided by your administrator."}, // 41
        {"دامنهٔ سرور","Server domain"}, // 42
        {"نام کاربری","Login name"}, // 43
        {"رمز عبور","Password"}, // 44
        {"باز کردن با قفل گوشی","Unlock with device lock"}, // 45
        {"کد اتصال پنج دقیقه‌ای","5-minute pairing code"}, // 46
        {"اتصال به حساب موجود","Link to existing account"}, // 47
        {"ورود معمولی","Standard sign-in"}, // 48
        {"ورود به حساب","Sign in"}, // 49
        {"هر سه فیلد را وارد کن","Fill in all three fields"}, // 50
        {"نشست ۴۸ ساعته  •  اتصال امن به دامنهٔ شخصی","48-hour session  •  Private server"}, // 51
        {"فارسی","فارسی"}, // 52
        {"باز کردن پیام‌ها","Unlock messages"}, // 53
        {"ابتدا قفل امن گوشی را فعال کن","Set a screen lock on your phone first"}, // 54
        {"اتصال امن به سرور…","Connecting securely…"}, // 55
        {"همگام‌سازی…","Syncing…"}, // 56
        {"برای ضبط صدا اجازهٔ میکروفون لازم است","Allow microphone access to record voice messages"}, // 57
        {"دائماً مسدود شده","Permanently blocked"}, // 58
        {"موقتاً مسدود شده","Temporarily blocked"}, // 59
        {"آیدی نامعتبر یا رزروشده است","Invalid or reserved username"}, // 60
        {"این آیدی قبلاً گرفته شده است","This username is taken"}, // 61
        {"نام کاربری یا رمز درست نیست","Incorrect login or password"}, // 62
        {"نشست تمام شد. دوباره وارد شو","Session expired. Sign in again."}, // 63
        {"کد اتصال نامعتبر یا منقضی است","Invalid or expired pairing code"}, // 64
        {"ظرفیت تکمیل است","Capacity reached"}, // 65
        {"عضویت یا مجوز تغییر کرده است. دوباره بررسی کن","Membership or permissions changed. Check again."}, // 66
        {"این حساب به گوشی دیگری متصل است","This account is linked to another phone"}, // 67
        {"استوری باید عکس یا ویدیوی حداکثر ۸ مگابایتی باشد","Choose a photo or video up to 8 MB"}, // 68
        {"درخواست حذف به همه نرسید. دوباره تلاش کن.","Some recipients missed the deletion request. Try again."}, // 69
        {"فایل باید حداکثر ۳۲ مگابایت باشد","File limit is 32 MB"}, // 70
        {"فضای سرور یا سهمیه کافی نیست","Insufficient storage or quota"}, // 71
        {"دامنه معتبر نیست","Invalid domain"}, // 72
        {"کمی بعد دوباره امتحان کن","Try again later"}, // 73
        {"مدت مسدودی نامعتبر است","Invalid block duration"}, // 74
        {"کلید معتبر نیست یا تغییر کرده","Key invalid or changed"}, // 75
        {"اتصال امن یا باز کردن کلید ممکن نشد","Unable to connect securely or unlock keys"}, // 76
        {"مخاطب فعال نیست یا مسدود شده","Contact is inactive or blocked"}, // 77
        {"فایل در دسترس نیست","File unavailable"}, // 78
        {"کلید مخاطب تغییر کرده است","This contact’s key has changed"}, // 79
        {"درخواست انجام نشد","Request failed"}, // 80
        {"ارسال به ","Send to "}, // 81
        {"ارسال","Send"}, // 82
        {"کپی شد","Copied"}, // 83
        {"آیدی عمومی","Public username"}, // 84
        {"۴ تا ۳۲ نویسه، با حرف انگلیسی شروع کن. فقط حروف انگلیسی، عدد و زیرخط. برای حذف کادر را خالی بگذار.","Use 4–32 letters, numbers or underscores, starting with an English letter. Clear to remove."}, // 85
        {"آیدی ذخیره شد","Username saved"}, // 86
        {"پیام‌های ذخیره‌شده","Saved Messages"}, // 87
        {"ربات مدیریت","Admin Bot"}, // 88
        {"عکس","Photo"}, // 89
        {"ویدیو","Video"}, // 90
        {"پیام صوتی","Voice message"}, // 91
        {"پیوست","Attachment"}, // 92
        {"چت‌ها","Chats"}, // 93
        {"مخاطبان","Contacts"}, // 94
        {"تماس‌ها","Calls"}, // 95
        {"پروفایل","Profile"}, // 96
        {"تنظیمات","Settings"}, // 97
        {"جست‌وجوی مخاطب","Search contacts"}, // 98
        {"همه","All"}, // 99
        {"شخصی","Private"}, // 100
        {"گروه‌ها","Groups"}, // 101
        {"کانال‌ها","Channels"}, // 102
        {"بایگانی","Archive"}, // 103
        {"پیام جدید","New message"}, // 104
        {"جست‌وجوی نام یا @آیدی","Search by name or @username"}, // 105
        {"نتیجه‌ای پیدا نشد","No results"}, // 106
        {"ساخت گروه","Create group"}, // 107
        {"ساخت کانال","Create channel"}, // 108
        {"ساخت حساب و مدیریت دسترسی‌ها","Manage accounts and permissions"}, // 109
        {"شما: ","You: "}, // 110
        {"یادداشت‌ها و فایل‌های شخصی","Personal notes and files"}, // 111
        {" عضو"," members"}, // 112
        {"در انتظار اولین ورود","Waiting for first sign-in"}, // 113
        {"شروع گفت‌وگو","Start chatting"}, // 114
        {"پیام","Message"}, // 115
        {"سنجاق شده","Pinned"}, // 116
        {"تماس صوتی","Voice call"}, // 117
        {"تماس تصویری","Video call"}, // 118
        {"برداشتن سنجاق","Unpin"}, // 119
        {"سنجاق کردن","Pin"}, // 120
        {"بیرون آوردن از بایگانی","Unarchive"}, // 121
        {"این مخاطب هنوز وارد نشده","This contact has not signed in yet"}, // 122
        {"متن پیام","Message text"}, // 123
        {"نام، شناسه یا آخرین پیام","Name, username or last message"}, // 124
        {"جست‌وجو","Search"}, // 125
        {"بستن","Close"}, // 126
        {"انتخاب آیدی عمومی","Set public username"}, // 127
        {"کپی آیدی","Copy username"}, // 128
        {"ویرایش آیدی","Edit username"}, // 129
        {"استوری من","My Story"}, // 130
        {"دستگاه‌های متصل","Linked devices"}, // 131
        {"زبان  •  Language","Language  •  فارسی"}, // 132
        {"آیدی عمومی  •  ","Username  •  "}, // 133
        {"ویرایش نام نمایشی","Edit display name"}, // 134
        {"نام نمایشی","Display name"}, // 135
        {"نامی که مخاطبان می‌بینند","Name visible to your contacts"}, // 136
        {"نام باید بین ۱ تا ۳۶ حرف باشد","Use 1–36 characters"}, // 137
        {"نام روی سرور ذخیره شد","Name saved on server"}, // 138
        {"ظاهر گفتگوها","Chat appearance"}, // 139
        {"روز","Light"}, // 140
        {"شب","Dark"}, // 141
        {"مثل گوشی","System"}, // 142
        {"اندازهٔ پیام‌ها  •  ","Message size  •  "}, // 143
        {"طرح پس‌زمینهٔ گفتگوها","Chat wallpaper"}, // 144
        {"پیش‌نمایش پیام در فهرست","Message previews"}, // 145
        {"اعلان و دستگاه‌ها","Notifications and devices"}, // 146
        {"توقف اعلان پس‌زمینه","Stop background alerts"}, // 147
        {"فعال کردن اعلان پس‌زمینه","Enable background alerts"}, // 148
        {"حریم خصوصی","Privacy"}, // 149
        {"ارسال رسید خواندن پیام","Read receipts"}, // 150
        {"ارسال رسید بازدید استوری","Story view receipts"}, // 151
        {"قفل فوری برنامه","Lock app now"}, // 152
        {"خروج از حساب","Log out"}, // 153
        {"تعویض حالت شب و روز","Switch theme"}, // 154
        {"گروه جدید","New group"}, // 155
        {"کانال جدید","New channel"}, // 156
        {"قفل کردن","Lock"}, // 157
        {"استوری تازه\nفقط برای مخاطب‌های انتخابی","New story\nSelected contacts only"}, // 158
        {"مشاهدهٔ استوری‌ها و بازدیدها","Stories and views"}, // 159
        {"استوری متنی","Text story"}, // 160
        {"عکس یا ویدیو تا ۸ مگابایت","Photo or video up to 8 MB"}, // 161
        {"استوری جدید","New story"}, // 162
        {"اینجا بنویس…","Write something…"}, // 163
        {"متن همراه عکس یا ویدیو","Photo or video caption"}, // 164
        {"رنگ ","Color "}, // 165
        {"نمایش تا ۲۴ ساعت • مهلت تحویل رسانه روی سرور تا ۲ ساعت","Visible for 24 hours • Server holds media for up to 2 hours"}, // 166
        {"چه کسانی ببینند؟","Who can see it?"}, // 167
        {"انتخاب مخاطب","Select contacts"}, // 168
        {"متن را وارد کن","Enter text"}, // 169
        {"در حال ارسال استوری…","Posting story…"}, // 170
        {"استوری برای ","Story sent to "}, // 171
        {" نفر ارسال شد"," people"}, // 172
        {"انتشار برای ","Share with "}, // 173
        {" نفر"," people"}, // 174
        {"هنوز مخاطب فعالی نیست.","No active contacts yet."}, // 175
        {"زمان استوری تمام شده","Story expired"}, // 176
        {"پخش ویدیو","Play video"}, // 177
        {"قبلی","Previous"}, // 178
        {"بازدیدها  ","Views  "}, // 179
        {"بازدیدهای ثبت‌شده","Recorded views"}, // 180
        {"هنوز بازدیدی ثبت نشده","No views yet"}, // 181
        {"حذف استوری","Delete story"}, // 182
        {"درخواست حذف برای مخاطبان؟","Request removal from recipients?"}, // 183
        {"درخواست حذف ارسال شد","Removal requested"}, // 184
        {"پاسخ خصوصی","Private reply"}, // 185
        {"بعدی","Next"}, // 186
        {"ساخت حساب جدید","Create account"}, // 187
        {"  •  در دسترس نیست","  •  Unavailable"}, // 188
        {"بازگشت","Back"}, // 189
        {"نام کانال","Channel name"}, // 190
        {"نام گروه","Group name"}, // 191
        {"جست‌وجوی نام یا شناسه","Search by name or username"}, // 192
        {"مخاطبان فعال • با احتساب خودت","Active contacts • Includes you"}, // 193
        {"لغو انتخاب","Clear"}, // 194
        {"ساخت و ارسال دعوت","Create and invite"}, // 195
        {"نام باید بین ۱ تا ۴۸ نویسه باشد","Use 1–48 characters"}, // 196
        {"ارسال دعوت…","Sending invitations…"}, // 197
        {"گفت‌وگو ساخته شد","Chat created"}, // 198
        {"ظرفیت تکمیل شد • با احتساب خودت","Full • Includes you"}, // 199
        {"مخاطبی پیدا نشد","No contacts found"}, // 200
        {"فقط مستر","Owner only"}, // 201
        {"برای مسدودی ساعتی، روزانه، دائمی یا رفع آن روی کاربر بزن.","Tap a user to block by hour, day or permanently, or to unblock."}, // 202
        {"حساب جدید","New account"}, // 203
        {"انصراف","Cancel"}, // 204
        {"ساخت","Create"}, // 205
        {"نام بین ۱ تا ۳۶ حرف باشد","Use 1–36 characters"}, // 206
        {"نام کاربری و رمز • فقط یک‌بار","Login and password • Shown once"}, // 207
        {"ذخیره کردم","Saved"}, // 208
        {"مسدود ساعتی","Block for hours"}, // 209
        {"مسدود روزانه","Block for days"}, // 210
        {"مسدود دائمی","Block permanently"}, // 211
        {"رفع مسدودی","Unblock"}, // 212
        {"تعداد ساعت","Hours"}, // 213
        {"تعداد روز","Days"}, // 214
        {" مشترک"," subscribers"}, // 215
        {"ذخیره روی این گوشی","Saved on this phone"}, // 216
        {"ارتباط رمزنگاری‌شده","Encrypted chat"}, // 217
        {"تماس","Call"}, // 218
        {"تماس با ","Call "}, // 219
        {"تماس مستقیم ممکن است نشانی شبکه را برای مخاطب آشکار کند. با خروج از برنامه تماس قطع می‌شود.","Direct calls may expose your IP address to your contact. Leaving the app ends the call."}, // 220
        {"جست‌وجوی پیام","Search messages"}, // 221
        {"گزینه‌های گفتگو","Chat options"}, // 222
        {"×   جست‌وجو در پیام‌ها  •  ","×   Search messages  •  "}, // 223
        {"فقط سازنده و مدیر می‌توانند منتشر کنند","Only the owner and admins can post"}, // 224
        {"ارسال غیرفعال است • وضعیت اعضا و اتصال را بررسی کن","Sending disabled • Check membership and connectivity"}, // 225
        {"لغو پاسخ یا ویرایش","Cancel reply or edit"}, // 226
        {"ایموجی و استیکر","Emoji and stickers"}, // 227
        {"ضبط پیام صوتی","Record voice message"}, // 228
        {"ارسال قبلی در حال انجام است","Still sending the previous message"}, // 229
        {"پاسخ به پیام","Reply to message"}, // 230
        {"ویرایش پیام","Edit message"}, // 231
        {"رسانه‌ها و فایل‌های محلی","Local media and files"}, // 232
        {"درخواست متن‌های قدیمی از مخاطب","Request older messages from contact"}, // 233
        {"درخواست فرستاده شد • مهلت پاسخ یک ساعت است","Requested • Response window is one hour"}, // 234
        {"شما","You"}, // 235
        {"  •  سازنده","  •  Owner"}, // 236
        {"  •  مدیر","  •  Admin"}, // 237
        {"  •  محدود","  •  Restricted"}, // 238
        {"قفل برنامه","Lock app"}, // 239
        {"رسانه‌ها و فایل‌ها","Media and files"}, // 240
        {"فایلی در این گفتگو نیست","No files in this chat"}, // 241
        {"پیوست تا ۳۲ مگابایت","Attachments up to 32 MB"}, // 242
        {"عکس، ویدیو یا GIF","Photo, video or GIF"}, // 243
        {"موسیقی و صدا","Music and audio"}, // 244
        {"فایل و سند","File or document"}, // 245
        {"ضبط صدا","Record audio"}, // 246
        {"ایموجی","Emoji"}, // 247
        {"استیکر","Stickers"}, // 248
        {"در حال رمزگذاری…","Encrypting…"}, // 249
        {"ارسال  ","Sending  "}, // 250
        {"٪","%"}, // 251
        {"ارسال شد","Sent"}, // 252
        {"تصویر خوانده نشد","Unable to read image"}, // 253
        {"ذخیرهٔ نسخهٔ بدون رمز بیرون از برنامه؟","Save an unencrypted copy outside the app?"}, // 254
        {"پیام‌های قبلی","Older messages"}, // 255
        {"هنوز پیامی نیست","No messages yet"}, // 256
        {"پیامی پیدا نشد","No matching messages"}, // 257
        {"فوروارد شده","Forwarded"}, // 258
        {"پیام در این صفحه نیست","Message not on this page"}, // 259
        {"باز کردن","Open"}, // 260
        {"ویرایش شده  ","edited  "}, // 261
        {"پاسخ","Reply"}, // 262
        {"ویرایش","Edit"}, // 263
        {"کپی متن","Copy text"}, // 264
        {"ذخیره در دستگاه","Save to device"}, // 265
        {"فوروارد","Forward"}, // 266
        {"حذف پیام","Delete message"}, // 267
        {"حذف پیام؟","Delete message?"}, // 268
        {"نسخه‌ای که روی گوشی طرف دیگر باقی بماند ممکن است هنگام بازیابی برگردد.","Messages on the other phone may reappear when history is restored."}, // 269
        {"فقط برای من","Delete for me"}, // 270
        {"درخواست حذف برای همه","Request deletion for everyone"}, // 271
        {"ارسال به","Forward to"}, // 272
        {"منو","Menu"}, // 273
        {"خطا در برقراری تماس","Could not place call"}, // 274
        {"روی گوشی دیگر پاسخ داده شد","Answered on another phone"}, // 275
        {"تماس پایان یافت","Call ended"}, // 276
        {"پاسخی دریافت نشد","No answer"}, // 277
        {"مجوز لازم برای تماس داده نشد","Call permission denied"}, // 278
        {"تماس تصویری ورودی","Incoming video call"}, // 279
        {"تماس صوتی ورودی","Incoming voice call"}, // 280
        {"در حال برقراری تماس…","Calling…"}, // 281
        {"بی‌صدا","Mute"}, // 282
        {"وصل میکروفون","Unmute"}, // 283
        {"بلندگو","Speaker"}, // 284
        {"گوشی","Earpiece"}, // 285
        {"تعویض دوربین","Switch camera"}, // 286
        {"رد تماس","Decline"}, // 287
        {"پایان","End"}, // 288
        {"ساخت ارتباط ممکن نشد","Could not set up connection"}, // 289
        {"اتصال…","Connecting…"}, // 290
        {"در انتظار پاسخ…","Waiting for answer…"}, // 291
        {"مسیر تماس برقرار نشد • تنظیم شبکه و TURN را بررسی کن","Connection failed • Check network and TURN"}, // 292
        {"راه‌اندازی صدا یا تصویر ممکن نشد","Could not start audio or video"}, // 293
        {"ارسال صدا","Send voice"}, // 294
        {"لغو ضبط","Cancel recording"}, // 295
        {"زمان ضبط به پایان رسید","Recording time limit reached"}, // 296
        {"میکروفون در دسترس نیست","Microphone unavailable"}, // 297
        {"ضبط خیلی کوتاه بود","Recording too short"}, // 298
        {"پخش یا مکث","Play or pause"}, // 299
        {"پخش این فرمت ممکن نیست","Cannot play this format"}, // 300
        {"قابل پخش نیست","Playback unavailable"}, // 301
        {"این گفت‌وگو در دسترس نیست","Chat unavailable"}, // 302
        {"بازیابی شد • برای پیام‌های قدیمی‌تر دوباره درخواست بده","Restored • Request again for older messages"}, // 303
        {"پیام نامعتبر دریافت شد","Invalid message received"}, // 304
        {"اتصال پس‌زمینه","Background connection"}, // 305
        {"پیام تازه","New message"}, // 306
        {"تماس ورودی","Incoming call"}, // 307
        {"بررسی پیام و تماس در پس‌زمینه","Checking for new messages and calls"}, // 308
        {"توقف","Stop"}, // 309
        {"رویداد تماس • برای بررسی برنامه را باز کن","Call activity • Open the app to check"}, // 310
        {"پیام تازه داری","New message"}, // 311
    };
}
