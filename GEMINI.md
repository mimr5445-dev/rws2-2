# GEMINI.md — تعليمات إلزامية لأي مساعد ذكاء اصطناعي (Google AI Studio / Gemini)

> **اقرأ هذا قبل أي تعديل أو رفع (push).**
> هذا الملف موجّه لك أيها المساعد: المشروع يحتوي على **بنية نشر وتحديث** يجب أن تبقى موجودة.

## 🚫 ممنوع حذف هذه الملفات أو المجلدات

| المسار | لماذا لا يُحذف |
|---|---|
| `.github/workflows/release.yml` | يبني ويوقّع وينشر كل إصدار تلقائياً. بدونة **لا تصل أي تحديثات للهاتف**. |
| `.github/workflows/branch-build.yml` | يفحص تجميع الفروع وينشر سجل الأخطاء في Issue. |
| `scripts/ci/version.py` | يحسب الإصدار التالي (`vX.Y.Z`) و`versionCode`. |
| `scripts/ci/make_manifest.py` | يولّد `update.json` الذي يقرأه مركز التحديثات داخل التطبيق. |
| `release-notes.json` | نصوص «ما الجديد» التي تظهر للمستخدم داخل التطبيق (بالعربية). |
| `AGENTS.md` · `GEMINI.md` | تعليمات الوكلاء. |
| `restore-pipeline.sh` | يستعيد كل ما سبق إن اختفى. |
| `app/src/main/java/com/aistudio/rakanstudio/update/` | محرّك التحديث (تنزيل + تحقق SHA-256 + تثبيت عبر مثبّت النظام). |
| `app/src/main/java/com/aistudio/rakanstudio/ui/screens/SettingsScreen.kt` | شاشة الإعدادات وقسم التحديثات. |
| `app/src/main/java/com/aistudio/rakanstudio/ui/viewmodel/UpdateViewModel.kt` | حالة التحديث (تقدّم، أخطاء، تثبيت). |
| `app/src/main/res/xml/file_paths.xml` | مسارات `FileProvider` لمشاركة ملف APK مع مثبّت النظام. |
| `app/src/main/AndroidManifest.xml` ← أذونات `INTERNET` و`REQUEST_INSTALL_PACKAGES` + تعريف `FileProvider` | بدونها لا يعمل التحديث. |
| `app/build.gradle.kts` ← حقول `applicationId`, `UPDATE_MANIFEST_URL`, إعداد `signingConfigs.releaseConfig`, قراءة `appVersionCode/appVersionName` | بدونها يفشل التوقيع والتحديث. |
| `MainActivity.kt` ← `SettingsRoute` و`UpdateViewModel` | يربط شاشة الإعدادات بالتنقّل. |
| `HubScreen.kt` ← `onOpenSettings` و`updateAvailable` | زر «الإعدادات» وشارة التحديث. |

**قواعد ثابتة لا تتغير:**

1. **لا تغيّر `applicationId`** (`com.aistudio.applet.czuiyy`) — تغييره يقطع كل التحديثات المثبّتة.
2. **لا تبنِ نسخة موقّعة يدوياً** ولا ترفع APK بالمرفقات. فقط ادفع الكود؛ خط الأنابيب يتكفل بالباقي.
3. **لا تستخدم التثبيت داخل التطبيق** (`PackageInstaller`) — التثبيت يجب أن يبقى عبر مثبّت النظام (`ACTION_VIEW` + `FileProvider`) كما هو.
4. عند تصدير المشروع من الاستوديو: **لا تستبدل شجرة المستودع كاملةً**. أضف/عدّل الملفات التي غيّرتها فقط، وأبقِ الملفات أعلاه كما هي.

---

## 🛠️ إذا لم تجد هذه الملفات (حُذفت عند رفع سابق)

لا تبدأ بإعادة كتابتها من الصفر. نفّذ واحداً من الأمرين:

```bash
# 1) فحص سريع: ما المفقود؟
./restore-pipeline.sh --check

# 2) استعادة تلقائية من آخر إصدار منشور (vX.Y.Z)
./restore-pipeline.sh
```

ثم أعد الوصلات الصغيرة إن أشار السكربت إلى أنها مفقودة:

- `MainActivity.kt`: أضف `object SettingsRoute` + `composable<SettingsRoute> { SettingsScreen(updateViewModel, …) }` + `val updateViewModel: UpdateViewModel = viewModel()`.
- `HubScreen.kt`: أضف الوسيطين `onOpenSettings` و`updateAvailable` وزر الإعدادات بجانب زر «الإصدارات».
- `AndroidManifest.xml`: أضف أذونات `INTERNET` و`REQUEST_INSTALL_PACKAGES` وتعريف `FileProvider` بمرجع `@xml/file_paths`.
- `app/build.gradle.kts`: أعدinist إعداد `releaseConfig` و`buildConfigField("UPDATE_MANIFEST_URL", …)`.

للتفاصيل الكاملة: [`AGENTS.md`](AGENTS.md) — القسم 7 «استعادة البنية».

---

## ✅ تحقق قبل كل رفع

```bash
./restore-pipeline.sh --check   # يجب أن تكون كل النتائج OK
```

بعد الرفع إلى `main`، خط الأنابيب سيبني `vX.Y.Z` جديداً وينشره، وسيظهر التحديث داخل التطبيق:
**الإعدادات ← التحديثات ← تحميل ← إكمال في مثبّت النظام**.
