# Keep the accessibility service entry point (referenced from the manifest by name).
-keep class app.opal.core.service.OpalAccessibilityService { *; }
-keep class app.opal.feature.intervention.InterventionActivity { *; }

# Enum constants are wire values in stored JSON, saved UI state, and intent extras.
-keep enum app.opal.core.model.** { *; }
