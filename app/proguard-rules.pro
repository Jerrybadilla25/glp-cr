# Reglas de ProGuard/R8.
#
# En este proyecto R8 está DESACTIVADO (isMinifyEnabled = false), así que este archivo
# solo existe para que el build no falle si algún día se activa.
# Si se activa, estas reglas son el mínimo necesario para que la app siga funcionando.

# kotlinx-serialization usa reflexión para los @Serializable.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class cr.glp.estaciones.**$$serializer { *; }
-keepclassmembers class cr.glp.estaciones.** {
    *** Companion;
}
-keepclasseswithmembers class cr.glp.estaciones.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# osmdroid
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**
