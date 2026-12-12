# BlockPop — Classic Puzzle Game

لعبة مكعبات بأسلوب Block Blast: لوحة 8×8، اسحب القطع من الصينية وأفلتها،
امسح الصفوف والأعمدة الكاملة، وسلّم النقاط مع مكافآت الكومبو. تعمل دون إنترنت.

## الملفات
- `app/src/main/java/com/blockpop/game/MainActivity.java` — النشاط وحوارات الإعدادات.
- `app/src/main/java/com/blockpop/game/GameView.java` — الرسم (Canvas) واللمس والسحب والجسيمات والصوت.
- `app/src/main/java/com/blockpop/game/BlockLogic.java` — منطق اللعبة النقي (قابل للاختبار بدون Android).
- `app/src/main/AndroidManifest.xml`, `app/src/main/res/` — تعريف التطبيق والأيقونة.

## البناء (Windows + Android SDK)
1. ثبّت JDK 17+ وAndroid SDK (منصة android-34 وbuild-tools 35.0.1).
2. عدّل مسارات SDK/JDK داخل `build_apk.ps1` عند الحاجة.
3. شغّل:
   `powershell -ExecutionPolicy Bypass -File build_apk.ps1 -VersionName 1.0.0 -VersionCode 1`
4. الناتج: `dist/BlockPop-1.0.0.apk` (موقّع بمفتاح محلي يُنشأ تلقائياً في `build/blockpop.keystore` — احتفظ به للترقيات).

## كيفية اللعب
- اسحب قطعة من الصينية إلى اللوحة (تظهر معاينة عند الموضع)، أو اضغطها ثم اضغط اللوحة.
- الصف/العمود الكامل يختفي ويمنح نقاطاً إضافية مع مكافأة التسلسل.
- تنتهي اللعبة عندما لا تناسب أي قطعة متبقية أي موضع.

الحزمة: `com.blockpop.game` — minSdk 26 / targetSdk 34.
