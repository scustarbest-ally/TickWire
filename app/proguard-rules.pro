-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# 保留四大组件与桌面小组件
-keep public class com.jin10telegraph.MainActivity { *; }
-keep public class com.jin10telegraph.service.** { *; }
-keep public class com.jin10telegraph.notify.** { *; }
-keep public class com.jin10telegraph.widget.** { *; }

# 保留数据模型类避免反射/序列化异常
-keep class com.jin10telegraph.data.** { *; }
