# QRMesh ProGuard / R8 rules
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
