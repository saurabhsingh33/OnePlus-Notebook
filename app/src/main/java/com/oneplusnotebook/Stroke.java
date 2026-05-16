package com.oneplusnotebook;

import android.graphics.Color;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

public class Stroke {
    public static final int TOOL_PEN = 0;
    public static final int TOOL_HIGHLIGHTER = 1;
    public static final int TOOL_ERASER = 2;
    public static final int TOOL_SELECT = 3;

    public String id;
    public int tool;
    public int color;
    public float size;
    public ArrayList<InkPoint> points = new ArrayList<>();

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        json.put("tool", tool);
        json.put("color", color);
        json.put("size", size);
        JSONArray pointArray = new JSONArray();
        for (InkPoint point : points) pointArray.put(point.toJson());
        json.put("points", pointArray);
        return json;
    }

    public static Stroke fromJson(JSONObject json) throws JSONException {
        Stroke stroke = new Stroke();
        stroke.id = json.optString("id", "stroke");
        stroke.tool = json.optInt("tool", TOOL_PEN);
        stroke.color = json.optInt("color", Color.BLACK);
        stroke.size = (float) json.optDouble("size", 5);
        JSONArray pointArray = json.optJSONArray("points");
        if (pointArray != null) {
            for (int i = 0; i < pointArray.length(); i++) {
                stroke.points.add(InkPoint.fromJson(pointArray.getJSONObject(i)));
            }
        }
        return stroke;
    }
}
