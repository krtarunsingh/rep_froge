# Gson reads these fields by name from the bundled catalog and persisted JSON.
# Keep constructors and field names so release and debug use the same format.
-keep,allowoptimization class com.tarunsingh.repforge.model.** {
    <init>(...);
    <fields>;
}
-keep,allowoptimization class com.tarunsingh.repforge.data.InitialProfile {
    <init>(...);
    <fields>;
}
-keep,allowoptimization class com.tarunsingh.repforge.data.Archive {
    <init>(...);
    <fields>;
}
-keep,allowoptimization class com.tarunsingh.repforge.data.ArchivedPhoto {
    <init>(...);
    <fields>;
}
