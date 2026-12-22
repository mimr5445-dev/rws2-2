# محرك ركان الأصلي (rakan3d) — البنية المعمارية

المحرك ثلاثي الأبعاد الوحيد للتطبيق كله، بلغة C++17 + OpenGL ES 3 عبر JNI.
كل العرض والتحريك والفيزياء تحدث هنا — لا محركات ويب ولا محركات موازية.

```
app/src/main/cpp/
├── core/                  # منطق المحرك (بلا اعتمادية على GL — يُختبر على أي مضيف)
│   ├── rakan_math.h       # vec/quat/mat4 (عمودية، توافق OpenGL)
│   ├── mini_json.h/.cpp   # محلّل JSON مصغّر
│   ├── glb_loader.h/.cpp  # glTF 2.0/GLB: شبكات، جلود، نسيج، حركات (+Draco)
│   ├── animator.h/.cpp    # تشغيل المقاطع، مزج الانتقال، استعراض بالزمن (seek)
│   ├── ik.h/.cpp          # IK تحليلي بعظامتين + كشف السلاسل تلقائياً
│   ├── physics.h/.cpp     # نوابض (شعر/أذيال) + دمى رخوة مع استعادة
│   └── engine.h/.cpp      # المشهد: الممثلون، الكاميرا، الإضاءة، التحديث، الاختيار
├── render/
│   ├── renderer.h/.cpp    # GLES3: تظليل جلدي (UBO)، إضاءة سينمائية، شبكة/هيكل/مفاصل، التقاط إطارات
├── third_party/
│   ├── draco/             # google/draco 1.5.7 (ضغط شبكات glTF)
│   └── stb_image.h        # فك ترميز PNG/JPG
├── jni_bridge.cpp         # ناقل الأوامر: nativeCall(json)→json + تحميل GLB + لمس + إطارات
├── CMakeLists.txt         # بناء NDK (draco عبر add_subdirectory، هدف: draco::draco)
└── tests/                 # اختبارات المضيف (g++): 30 اختباراً على نماذج حقيقية
    ├── host_tests.cpp
    └── build_host_tests.sh
```

## مبادئ التصميم (قابل للتطور)

1. **فصل المنطق عن العرض**: `core/` لا ي include أي رأس GL — يُبنى ويُختبر على سطح المكتب
   (`bash app/src/main/cpp/tests/build_host_tests.sh`) قبل أي بناء أندرويد.
2. **ناقل أوامر واحد**: الواجهة Kotlin تتكلم مع المحرك عبر `nativeCall(handle, json)`
   بأوامر JSON (`playClip`, `seek`, `ikGrab`, `toggleRagdoll`, `lighting`, `camera`,
   `pick`, `setTint`, …) — إضافة ميزة = إضافة case واحد في `jni_bridge.cpp`.
3. **نموذج GLB هو المصدر**: كل الأصول تُحمَّل كـ GLB (مع Draco)، والحركة من مقاطع glTF.
   ملفات الكاش في الذاكرة حسب `assetPath` — إعادة إنشاء الممثل = مشاركة النموذج.
4. **ترتيب التحديث الثابت** (لكل ممثل): مزج الحركة ← مصفوفات العالم ← الفيزياء ← IK.
5. **التقاط الإطارات** عبر `nativeFrame(handle, dt, capture)` — لقطات وفيديو من نفس الخيط.

## اختبارات

```bash
bash app/src/main/cpp/tests/build_host_tests.sh   # نجاح = ALL C++ CORE TESTS PASSED ✅
```

الاختبارات تغطي: تحميل 12 نموذجاً حقيقياً (Mixamo/Quaternius/مدن Draco)، التحريك والمزج،
الـ IK، النوابض، الدمى الرخوة، ومشاهد متعددة الممثلين.

## بناء أندرويد

`app/build.gradle.kts` → externalNativeBuild → `CMakeLists.txt` (NDK 27.3، C++17،
`ANDROID_STL=c++_static`). المكتبة الناتجة: `librakan3d.so`.
