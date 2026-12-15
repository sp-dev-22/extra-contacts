# R8 is enabled for release builds. Compose / AndroidX ship their own
# consumer rules; no custom keep rules are needed for this app (no
# reflection, no serialisation frameworks).
-dontwarn org.jetbrains.annotations.**
