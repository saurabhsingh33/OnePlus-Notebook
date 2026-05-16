package com.oneplusnotebook;

import android.graphics.Color;
import org.json.JSONException;
import org.json.JSONObject;

public class RecognizedText {
    public String id;
    public String text;
    public float x; // normalized
    public float y; // normalized (baseline)
    public float size; // normalized relative to page height
    public float confidence;
    public int color;
    public String groupId;

    public RecognizedText(String id, String text, float x, float y, float size, float confidence, int color) {
        this.id = id;
        this.text = text;
        this.x = x;
        this.y = y;
        this.size = size;
        this.confidence = confidence;
        this.color = color;
        this.groupId = null;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        json.put("text", text);
        json.put("x", x);
        json.put("y", y);
        json.put("size", size);
        json.put("confidence", confidence);
        json.put("color", color);
        if (groupId != null) json.put("groupId", groupId);
        return json;
    }

    public static RecognizedText fromJson(JSONObject json) {
        RecognizedText rt = new RecognizedText(
            json.optString("id", "rt"),
            json.optString("text", ""),
            (float) json.optDouble("x", 0),
            (float) json.optDouble("y", 0),
            (float) json.optDouble("size", 0.05),
            (float) json.optDouble("confidence", 1.0),
            json.optInt("color", Color.BLACK)
        );
        rt.groupId = json.optString("groupId", null);
        return rt;
    }
}
