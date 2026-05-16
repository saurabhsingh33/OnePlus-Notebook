package com.oneplusnotebook;

import org.json.JSONException;
import org.json.JSONObject;

public class InkPoint {
    public float x;
    public float y;
    public float pressure;
    public float tilt;

    public InkPoint(float x, float y, float pressure, float tilt) {
        this.x = x;
        this.y = y;
        this.pressure = pressure;
        this.tilt = tilt;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("x", x);
        json.put("y", y);
        json.put("pressure", pressure);
        json.put("tilt", tilt);
        return json;
    }

    public static InkPoint fromJson(JSONObject json) {
        return new InkPoint(
                (float) json.optDouble("x", 0),
                (float) json.optDouble("y", 0),
                (float) json.optDouble("pressure", 0.55),
                (float) json.optDouble("tilt", 0)
        );
    }
}
