package com.oneplusnotebook;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

public class Book {
    public String id;
    public String title;
    public int coverIndex;
    public int pageIndex;
    public long updatedAt;
    public ArrayList<Page> pages = new ArrayList<>();

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("id", id);
        json.put("title", title);
        json.put("coverIndex", coverIndex);
        json.put("pageIndex", pageIndex);
        json.put("updatedAt", updatedAt);
        JSONArray pageArray = new JSONArray();
        for (Page page : pages) pageArray.put(page.toJson());
        json.put("pages", pageArray);
        return json;
    }

    public static Book fromJson(JSONObject json) throws JSONException {
        Book book = new Book();
        book.id = json.optString("id", "book");
        book.title = json.optString("title", "Untitled Book");
        book.coverIndex = json.optInt("coverIndex", 0);
        book.pageIndex = Math.max(0, json.optInt("pageIndex", 0));
        book.updatedAt = json.optLong("updatedAt", System.currentTimeMillis());
        JSONArray pageArray = json.optJSONArray("pages");
        if (pageArray != null) {
            for (int i = 0; i < pageArray.length(); i++) {
                book.pages.add(Page.fromJson(pageArray.getJSONObject(i)));
            }
        }
        if (book.pages.isEmpty()) book.pages.add(new Page("page"));
        book.pageIndex = Math.min(book.pageIndex, book.pages.size() - 1);
        return book;
    }
}
