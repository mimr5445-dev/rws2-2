# AGENTS.md — كيف يعمل مستودع Rakan Studio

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

## 7. تحذير مهم عند التصدير من Google AI Studio / Android Studio

رفع المشروع من الاستوديو يستبدل شجرة المستودع بالكامل، وقد **يحذف** مجلد `.github/`
(ومنه خط الأنابيب). بعد أي رفع كهذا تأكد:

```bash
git checkout <آخر-التزام-فيه-.github> -- .github
git commit -m "ci: restore release pipeline" && git push
```

ولتفادي ذلك: أبقِ `.github/` و`release-notes.json` و`AGENTS.md` و`scripts/ci/` داخل
نسخة المشروع لديك في الاستوديو.

---

## 8. أوامر سريعة

```bash
# بناء محلي (debug)
./gradlew :app:assembleDebug

# بناء موقّع محلياً (يتطلب keystore.properties أو متغيرات RAKAN_*)
./gradlew :app:assembleRelease -PappVersionName=1.0.7 -PappVersionCode=1000007

# ما المفتاح الذي سيُستخدم؟
./gradlew :app:printSigningInfo
```
