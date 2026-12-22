# AGENTS.md — كيف يعمل مستودع Rakan Studio

> ## 🚫 لا تحذف هذه الملفات (تعليمات إلزامية لأي وكيل أو أداة تصدير)
>
> | المسار | الدور |
> |---|---|
> | `.github/workflows/release.yml` · `.github/workflows/branch-build.yml` | البناء والتوقيع والنشر التلقائي |
> | `scripts/ci/version.py` · `scripts/ci/make_manifest.py` | حساب الإصدار وتوليد `update.json` |
> | `release-notes.json` | نصوص «ما الجديد» داخل التطبيق |
> | `GEMINI.md` · `AGENTS.md` · `restore-pipeline.sh` | تعليمات الوكلاء وأداة الاستعادة |
> | `app/src/main/java/com/aistudio/rakanstudio/update/` | محرّك التحديث |
> | `SettingsScreen.kt` · `UpdateViewModel.kt` · `res/xml/file_paths.xml` | واجهة مركز التحديثات |
>
> أدوات التصدير (Google AI Studio / Android Studio) قد ترفع شجرة مشروع كاملة فتحذف ما ليس
> في نسختها المحلية. **بعد كل تصدير نفّذ:** `./restore-pipeline.sh --check`
> وإن ظهر نقص: `./restore-pipeline.sh` (انظر القسم 7).
>
> **ممنوع أيضاً:** تغيير `applicationId` · رفع APK موقّع يدوياً بالمرفقات · استخدام
> `PackageInstaller` داخل التطبيق بدل مثبّت النظام.

> اقرأ هذا الملف أولاً. كل وكيل (أو مطوّر) يدخل المستودع يجب أن يفهم من هنا:
> كيف يُبنى التطبيق، كيف يُوقَّع، وكيف تصل التحديثات إلى هواتف المستخدمين.

---

## 1. القاعدة الذهبية

**لا تبنِ إصداراً يدوياً ولا ترفع APK بالمرفقات يدوياً.**
كل ما عليك فعله: عدّل الكود ثم ادفع (push) إلى `main`.
خط الأنابيب `.github/workflows/release.yml` يبني ويوقّع وينشر تلقائياً،
والتطبيق على الهاتف يكتشف التحديث من نفسه.

```
تعديل الكود ──push main──▶ GitHub Actions
                              ├─ يقرأ مفتاح التوقيع الدائم من أسرار المستودع
                              ├─ يحسب الإصدار التالي (vX.Y.Z)
                              ├─ يبني APK للإصدار (release) ويوقّعه
                              ├─ يولّد update.json (بيانات الإصدار + الإضافات)
                              └─ ينشر Release فيه APK + update.json
                                        │
هاتف المستخدم ◀── releases/latest/download/update.json ──┘
        └─ الإعدادات ← التحديثات ← تحميل ← مثبّت النظام
```

---

## 2. قواعد الإصدارات (Versioning)

| العنصر | القاعدة |
|---|---|
| الوسم (tag) | `vMAJOR.MINOR.PATCH` — أول إصدار `v1.0.0` |
| `versionName` | نفس الوسم بدون `v` (مثال `1.0.7`) |
| `versionCode` | `MAJOR*1_000_000 + MINOR*1_000 + PATCH` (مثال `1000007`) |
| الزيادة | تلقائية: patch لكل دفعة، ويمكن `minor`/`major` من تشغيل يدوي |

`versionCode` يجب أن يزيد دائماً، وإلا يرفض أندرويد التثبيت فوق النسخة المثبّتة.

---

## 3. خط الأنابيب (workflows)

| الملف | متى يعمل | ماذا يفعل |
|---|---|---|
| `.github/workflows/release.yml` | push إلى `main` + تشغيل يدوي | بناء موقّع + نشر Release + `update.json` |
| `.github/workflows/branch-build.yml` | push إلى أي فرع آخر | فحص تجميع فقط (`assembleDebug`)، وينشر سجل الفشل في Issue باسم `CI build logs` |

### تشغيل يدوي

```bash
gh workflow run release.yml --ref main -f bump=patch
gh workflow run release.yml --ref main -f build_only=true   # بناء وفحص دون نشر
```

### قراءة السجلات (مهم للوكلاء)

تنزيل سجلات Actions عبر الشبكة قد يكون محجوباً. لذلك أي فشل يُنشر تلقائياً
كتعليق في Issue ثابت اسمه **`CI build logs`**، ويُقرأ هكذا:

```bash
gh issue list --search "CI build logs" --state open
gh issue view <number> --comments
```

---

## 4. التوقيع (Signing) — دائم وثابت

- المفتاح موجود في **أسرار المستودع (Repository secrets)**، ولا يُقرأ هنا ولا يُطبع أبداً.
- الأسماء المدعومة (أول اسم موجود يُستخدم):
  - keystore (base64): `KEYSTORE_BASE64` · `KEYSTORE_B64` · `ANDROID_KEYSTORE_BASE64` · `RAKAN_KEYSTORE_BASE64` · `SIGNING_KEYSTORE_BASE64` · `RELEASE_KEYSTORE_BASE64` · `KEYSTORE` · `KEYSTORE_FILE` · `KEYSTORE_JKS_BASE64` · `KEYSTORE_JKS` · `ANDROID_KEYSTORE` · `RELEASE_KEYSTORE` · `KEYSTORE_DATA` · `ANDROID_KEYSTORE_FILE` · `SIGNING_KEY` · `RELEASE_KEY`
  - كلمة سر المخزن: `KEYSTORE_PASSWORD` · `STORE_PASSWORD` · `ANDROID_KEYSTORE_PASSWORD` · `RAKAN_KEYSTORE_PASSWORD` · `SIGNING_STORE_PASSWORD` · `RELEASE_STORE_PASSWORD` · `KEYSTORE_PASS` · `KEY_STORE_PASSWORD`
  - الاسم المستعار (اختياري، يُكتشف تلقائياً): `KEY_ALIAS` · `ANDROID_KEY_ALIAS` · `RAKAN_KEY_ALIAS` · `KEYSTORE_KEY_ALIAS` · `ALIAS` · `SIGNING_KEY_ALIAS` · `RELEASE_KEY_ALIAS`
  - كلمة سر المفتاح (اختياري، افتراضياً = كلمة سر المخزن): `KEY_PASSWORD` · `ANDROID_KEY_PASSWORD` · `RAKAN_KEY_PASSWORD` · `SIGNING_KEY_PASSWORD` · `RELEASE_KEY_PASSWORD` · `KEYSTORE_KEY_PASSWORD`
- الخط يتحقق بـ `apksigner verify` **ويقارن بصمة الشهادة** مع بصمة المخزن؛ إن اختلفت يفشل البناء
  (حماية من نشر نسخة لا يمكن تثبيتها فوق الحالية).
- البناء المحلي بدون أسرار يستخدم مفتاح debug — لا تنشر ناتجه أبداً.

### التجديد (نادراً فقط)

إذا ضاع المفتاح: ولّد مفتاحاً جديداً، وحدّث الأسرار، و**غيّر `applicationId`** أو اطلب من
المستخدم إلغاء التثبيت مرة واحدة — لأن أندرويد يرفض تحديث نسخة بمفتاح مختلف.

---

## 5. مركز التحديثات داخل التطبيق

- **الكود:** `app/src/main/java/com/aistudio/rakanstudio/update/`
  - `UpdateRepository` — يجلب بيان التحديث (`update.json`).
  - `ApkUpdateManager` — يُنزّل الحزمة (مع SHA-256) ثم يفتح **مثبّت النظام الخارجي**.
  - `AppSigningInfo` — بصمة شهادة التوقيع (للعرض في «عن التطبيق»).
- **الواجهة:** `ui/screens/SettingsScreen.kt` (الإعدادات ← التحديثات) + شارة في `HubScreen`.
- **البيانات:** `ui/viewmodel/UpdateViewModel.kt`.
- **نماذج JSON:** `update/UpdateModels.kt` — يجب أن تبقى متوافقة مع `update.json` الذي يولّده
  `scripts/ci/make_manifest.py`.

### التحديث الجزئي (Delta) — لا تُلغِه

- `scripts/ci/make_patch.py` يبني فرقاً بين APK الإصدار السابق وAPK الجديد، ويُنشر مع كل إصدار
  باسم `patch-v<prev>-to-v<new>.bin`، ويُوثَّق في `update.json`
  (`patchUrl`, `patchSize`, `patchSha256`, `patchFromVersionCode`, `patchFromSha256`).
- `update/PatchApplier.kt` يعيد بناء الحزمة الكاملة على الجهاز من APK المثبّت + الفرق،
  ثم يتحقق من SHA-256 قبل التثبيت. أي فشل → تنزيل الحزمة الكاملة تلقائياً.
- **لا تستخدم `PackageInstaller` ولا تثبيتاً صامتاً** — التثبيت يبقى عبر مثبّت النظام.

### عنوان البيان (ثابت لا يتغير)

```
https://github.com/mimr5445-dev/rws2-2/releases/latest/download/update.json
```

يمكن تجاوزه عند البناء بـ `-PupdateManifestUrl=...` أو `-PrakanRepo=owner/repo`.

### التثبيت "خارج التطبيق" — قاعدة لا تُخالف

ممنوع استخدام `PackageInstaller` داخل العملية، أو أي تثبيت صامت.
الطريقة الصحيحة الموجودة هنا:

```kotlin
val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apkFile)
context.startActivity(Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, "application/vnd.android.package-archive")
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
})
```

هذا يفتح `com.android.packageinstaller` في **عملية مستقلة**، فيستمر التثبيت حتى لو أُوقف
تطبيقنا أو أُغلق — وهذا سبب عدم فشل التثبيت في هذه النسخة.

---

## 6. ملاحظات التحديث (Release notes)

- ملف `release-notes.json` في الجذر: مفتاحه الوسم `vX.Y.Z`، وقيمته `{ "title", "notes": [...] }`.
- إن لم يوجد مدخل للوسم، يأخذ الخط رسائل الالتزامات (`git log`) تلقائياً كملاحظات.
- الملاحظات تظهر في التطبيق داخل قسم التحديثات ولكل إصدار في السجل.

---

## 7. استعادة البنية إذا حُذفت (سيناريو متكرر)

عند التصدير من Google AI Studio أو Android Studio قد يُرفع المشروع كشجرة كاملة،
فتُحذف ملفات ليست في نسخة الاستوديو المحلية — ومنها `.github/`, `scripts/ci/`,
`GEMINI.md`, `AGENTS.md`, `release-notes.json`, ومجلد `update/`، وقد ترتد
`MainActivity.kt` / `HubScreen.kt` / `AndroidManifest.xml` / `app/build.gradle.kts`
إلى نسخ قديمة بلا وصلات التحديث.

### 7.1 الفحص والاستعادة (أمر واحد)

```bash
./restore-pipeline.sh --check   # يعرض كل ملف/وصلة: OK أو MISSING
./restore-pipeline.sh           # يستعيد من آخر وسم إصدار (vX.Y.Z)
./restore-pipeline.sh v1.0.1    # أو من وسم/التزام محدد
```

السكربت يستعيد الملفات الغائبة فقط، ويستعيد `MainActivity.kt`/`HubScreen.kt`/
`AndroidManifest.xml`/`app/build.gradle.kts` **فقط إذا كانت غائبة كلياً**،
حتى لا يطمس تعديلات أحدث.

### 7.2 الوصلات التي يجب إعادتها يدوياً بعد الارتداد

| الملف | المطلوب |
|---|---|
| `MainActivity.kt` | `object SettingsRoute` · `composable<SettingsRoute> { SettingsScreen(updateViewModel, onBack) }` · `val updateViewModel: UpdateViewModel = viewModel()` · تمرير `onOpenSettings`/`updateAvailable` إلى `HubScreen` |
| `HubScreen.kt` | الوسيطان `onOpenSettings: () -> Unit = {}` و`updateAvailable: Boolean = false` و`updateVersionLabel: String? = null`، وزر الإعدادات `testTag("hub_settings_pill")` بجانب زر «الإصدارات» |
| `AndroidManifest.xml` | `INTERNET` · `ACCESS_NETWORK_STATE` · `REQUEST_INSTALL_PACKAGES` · `provider` باسم `androidx.core.content.FileProvider` بمرجع `@xml/file_paths` وسلطة `${applicationId}.updates` |
| `app/build.gradle.kts` | `versionCode = appVersionCode` / `versionName = appVersionName` من خصائص Gradle · `buildConfigField("UPDATE_MANIFEST_URL", …)` · `signingConfigs.create("releaseConfig")` من `RAKAN_*` أو `keystore.properties` |

بعد الإصلاح: `./restore-pipeline.sh --check` يجب أن يطبع «كل الملفات والوصلات موجودة ✅».

### 7.3 حماية تلقائية في خط الأنابيب

`release.yml` يبدأ بخطوة **حراسة**: تتحقق من الملفات والوصلات قبل البناء.
- إن غابت ملفات الدعم → تستعيدها من آخر وسم تلقائياً وتدفعها إلى `main` (بدون تشغيل متكرر).
- إن غابت وصلات داخل ملفات موجودة → **يفشل البناء عمداً** ويُنشر تقرير واضح في Issue
  `CI build logs` بالملف والسطر المطلوب، فلا يُنشر إصدار ناقص للمستخدمين أبداً.

### 7.4 إن كنت تعمل بدون وصول إلى `git`

أضف الملفات يدوياً من صفحة الإصدارات: افتح آخر Release → تنزيل المصدر
(Source code) أو اطلب من المستخدم تنزيل نسخة المستودع، ثم انسخ:
`.github/`, `scripts/ci/`, `AGENTS.md`, `GEMINI.md`, `restore-pipeline.sh`,
`release-notes.json`, `app/src/main/java/com/aistudio/rakanstudio/update/`.

## 8. أوامر سريعة

```bash
# بناء محلي (debug)
./gradlew :app:assembleDebug

# بناء موقّع محلياً (يتطلب keystore.properties أو متغيرات RAKAN_*)
./gradlew :app:assembleRelease -PappVersionName=1.0.7 -PappVersionCode=1000007

# ما المفتاح الذي سيُستخدم؟
./gradlew :app:printSigningInfo

# هل بنية التحديث والنشر سليمة؟
./restore-pipeline.sh --check
```
