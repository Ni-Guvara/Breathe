package dev.breathe.check;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Base64;
import android.util.Xml;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.xmlpull.v1.XmlSerializer;

/** Read one Breathe window without requiring an animation-free idle interval. */
public final class WindowProbe extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            UiAutomation connection = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            android.os.SystemClock.sleep(300);
            AccessibilityNodeInfo root = connection.getRootInActiveWindow();
            if (root == null) result.putString("probe", "No active window");
            else if (!"app.opal.onesec".contentEquals(root.getPackageName()))
                result.putString("probe", "Not Breathe");
            if (root != null && "app.opal.onesec".contentEquals(root.getPackageName())) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                XmlSerializer writer = Xml.newSerializer();
                writer.setOutput(buffer, "UTF-8");
                writer.startTag(null, "hierarchy");
                visit(root, writer);
                writer.endTag(null, "hierarchy");
                writer.flush();
                result.putString("tree", Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP));
            }
        } catch (Exception e) {
            result.putString("failure", e.getClass().getSimpleName());
        }
        finish(0, result);
    }

    private void visit(AccessibilityNodeInfo node, XmlSerializer xml) throws IOException {
        if (!"app.opal.onesec".contentEquals(node.getPackageName())) return;
        xml.startTag(null, "node");
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        xml.attribute(null, "package", "app.opal.onesec");
        xml.attribute(null, "bounds", r.toShortString());
        xml.attribute(null, "checked", Boolean.toString(node.isChecked()));
        xml.attribute(null, "enabled", Boolean.toString(node.isEnabled()));
        xml.attribute(null, "visible", Boolean.toString(node.isVisibleToUser()));
        if (node.getText() != null) xml.attribute(null, "text", node.getText().toString());
        if (node.getContentDescription() != null)
            xml.attribute(null, "content-desc", node.getContentDescription().toString());
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) visit(child, xml);
        }
        xml.endTag(null, "node");
    }
}