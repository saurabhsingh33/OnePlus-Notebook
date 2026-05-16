package com.oneplusnotebook;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

public class Page {
    public String id;
    public ArrayList<Stroke> strokes = new ArrayList<>();
    public ArrayList<RecognizedText> recognizedTexts = new ArrayList<>();

    public Page(String id) {
        this.id = id;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        JSONArray strokeArray = new JSONArray();
        for (Stroke stroke : strokes) strokeArray.put(stroke.toJson());
        json.put("strokes", strokeArray);
        JSONArray textArray = new JSONArray();
        for (RecognizedText rt : recognizedTexts) textArray.put(rt.toJson());
        json.put("recognizedTexts", textArray);
        return json;
    }

    public static Page fromJson(JSONObject json) throws JSONException {
        Page page = new Page(json.optString("id", "page"));
        JSONArray strokeArray = json.optJSONArray("strokes");
        if (strokeArray != null) {
            for (int i = 0; i < strokeArray.length(); i++) {
                page.strokes.add(Stroke.fromJson(strokeArray.getJSONObject(i)));
            }
        }
        JSONArray textArray = json.optJSONArray("recognizedTexts");
        if (textArray != null) {
            for (int i = 0; i < textArray.length(); i++) {
                page.recognizedTexts.add(RecognizedText.fromJson(textArray.getJSONObject(i)));
            }
        }
        return page;
    }
}
