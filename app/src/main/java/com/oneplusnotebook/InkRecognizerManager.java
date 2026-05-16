package com.oneplusnotebook;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel;
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier;
import com.google.mlkit.vision.digitalink.recognition.Ink;

import java.lang.reflect.Method;
import java.util.List;

public class InkRecognizerManager {
    public interface RecognitionListener {
        void onSuccess(String text, float confidence);
        void onFailure(Exception e);
    }

    private final Context context;
    private DigitalInkRecognizer recognizer = null;
    private boolean modelReady = false;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public InkRecognizerManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean isReady() {
        return modelReady && recognizer != null;
    }

    public void ensureModelReady(Runnable onReady) {
        if (isReady()) {
            if (onReady != null) mainHandler.post(onReady);
            return;
        }
        try {
            DigitalInkRecognitionModelIdentifier modelIdentifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US");
            DigitalInkRecognitionModel model = DigitalInkRecognitionModel.builder(modelIdentifier).build();

            // Use RemoteModelManager to ensure the model is downloaded before creating the native client.
            try {
                RemoteModelManager remoteModelManager = RemoteModelManager.getInstance();
                Log.d("InkRec", "ensureModelReady: checking if model is downloaded");
                final DigitalInkRecognitionModel finalModel = model;
                remoteModelManager.isModelDownloaded(model)
                        .addOnSuccessListener(new OnSuccessListener<Boolean>() {
                            @Override
                            public void onSuccess(Boolean isDownloaded) {
                                Log.d("InkRec", "isModelDownloaded returned: " + String.valueOf(isDownloaded));
                                if (isDownloaded != null && isDownloaded) {
                                    createClientAndNotify(finalModel, onReady);
                                } else {
                                    remoteModelManager.download(finalModel, new DownloadConditions.Builder().build())
                                            .addOnSuccessListener(new OnSuccessListener<Void>() {
                                                @Override
                                                public void onSuccess(Void unused) {
                                                    Log.d("InkRec", "Model download succeeded");
                                                    createClientAndNotify(finalModel, onReady);
                                                }
                                            })
                                            .addOnFailureListener(new OnFailureListener() {
                                                @Override
                                                public void onFailure(Exception e) {
                                                    Log.e("InkRec", "Model download failed", e);
                                                    // Do not create the native client if model download failed — caller can retry.
                                                    if (onReady != null) mainHandler.post(onReady);
                                                }
                                            });
                                }
                            }
                        })
                        .addOnFailureListener(new OnFailureListener() {
                            @Override
                            public void onFailure(Exception e) {
                                Log.w("InkRec", "isModelDownloaded check failed", e);
                                // Try to download as a fallback
                                remoteModelManager.download(model, new DownloadConditions.Builder().build())
                                        .addOnSuccessListener(new OnSuccessListener<Void>() {
                                            @Override
                                            public void onSuccess(Void unused) {
                                                createClientAndNotify(model, onReady);
                                            }
                                        })
                                        .addOnFailureListener(new OnFailureListener() {
                                            @Override
                                            public void onFailure(Exception e) {
                                                Log.e("InkRec", "Model download fallback failed", e);
                                                if (onReady != null) mainHandler.post(onReady);
                                            }
                                        });
                            }
                        });
                return;
            } catch (NoClassDefFoundError | Exception ex) {
                Log.w("InkRec", "RemoteModelManager flow unavailable", ex);
            }

            // As an absolute fallback (should be avoided) attempt to create client directly — may fail if model missing.
            createClientAndNotify(model, onReady);
        } catch (Exception e) {
            Log.e("InkRec", "Model setup error", e);
            if (onReady != null) mainHandler.post(() -> onReady.run());
        }
    }

    private void createClientAndNotify(DigitalInkRecognitionModel model, Runnable onReady) {
        try {
            DigitalInkRecognizerOptions options = DigitalInkRecognizerOptions.builder(model).build();
            recognizer = DigitalInkRecognition.getClient(options);
            modelReady = true;
            if (onReady != null) mainHandler.post(onReady);
        } catch (Exception e) {
            Log.e("InkRec", "Client creation failed", e);
            if (onReady != null) mainHandler.post(onReady);
        }
    }

    public void recognizeStrokes(final List<Stroke> strokes, final int viewWidth, final int viewHeight, final RecognitionListener listener) {
        if (strokes == null || strokes.isEmpty()) {
            if (listener != null) listener.onFailure(new IllegalArgumentException("No strokes"));
            return;
        }
        ensureModelReady(() -> {
            try {
                Ink.Builder inkBuilder = Ink.builder();
                for (Stroke s : strokes) {
                    Ink.Stroke.Builder sb = Ink.Stroke.builder();
                    for (InkPoint p : s.points) {
                        sb.addPoint(Ink.Point.create(Math.round(p.x * viewWidth), Math.round(p.y * viewHeight)));
                    }
                    inkBuilder.addStroke(sb.build());
                }
                Ink ink = inkBuilder.build();
                recognizer.recognize(ink)
                        .addOnSuccessListener(new OnSuccessListener<Object>() {
                            @Override
                            public void onSuccess(Object resultObj) {
                                try {
                                    Method getCandidates = null;
                                    try {
                                        getCandidates = resultObj.getClass().getMethod("getCandidates");
                                    } catch (NoSuchMethodException nsme) {
                                    }
                                    if (getCandidates == null) {
                                        if (listener != null) listener.onFailure(new Exception("No recognition result"));
                                        return;
                                    }
                                    Object candidatesObj = getCandidates.invoke(resultObj);
                                    if (!(candidatesObj instanceof java.util.List)) {
                                        if (listener != null) listener.onFailure(new Exception("No recognition result"));
                                        return;
                                    }
                                    java.util.List<?> candidates = (java.util.List<?>) candidatesObj;
                                    if (candidates.isEmpty()) {
                                        if (listener != null) listener.onFailure(new Exception("No candidates"));
                                        return;
                                    }
                                    Object best = candidates.get(0);
                                    String rawText = null;
                                    try {
                                        Method getText = best.getClass().getMethod("getText");
                                        Object txt = getText.invoke(best);
                                        rawText = txt != null ? txt.toString() : "";
                                    } catch (NoSuchMethodException ex) {
                                        rawText = best.toString();
                                    }
                                    float confidence = 1f;
                                    try {
                                        Method m = best.getClass().getMethod("getScore");
                                        Object v = m.invoke(best);
                                        if (v instanceof Number) confidence = ((Number) v).floatValue();
                                    } catch (Exception ex) {
                                    }
                                    final String finalText = rawText == null ? "" : rawText;
                                    final float finalConfidence = confidence;
                                    if (listener != null) mainHandler.post(() -> listener.onSuccess(finalText, finalConfidence));
                                } catch (Exception e) {
                                    Log.e("InkRec", "Recognition reflection failed", e);
                                    if (listener != null) mainHandler.post(() -> listener.onFailure(e));
                                }
                            }
                        })
                        .addOnFailureListener(new OnFailureListener() {
                            @Override
                            public void onFailure(Exception e) {
                                Log.e("InkRec", "Recognition failed", e);
                                if (listener != null) mainHandler.post(() -> listener.onFailure(e));
                            }
                        });
            } catch (Exception e) {
                if (listener != null) mainHandler.post(() -> listener.onFailure(e));
            }
        });
    }

    public void runSyntheticRecognitionTest() {
        try {
            Ink.Builder inkBuilder = Ink.builder();
            Ink.Stroke.Builder sb = Ink.Stroke.builder();
            sb.addPoint(Ink.Point.create(10, 10));
            sb.addPoint(Ink.Point.create(100, 100));
            inkBuilder.addStroke(sb.build());
            final Ink ink = inkBuilder.build();
            ensureModelReady(() -> {
                if (recognizer == null) {
                    Log.e("InkRec", "Synthetic test: recognizer is null after ensureModelReady");
                    return;
                }
                Log.d("InkRec", "Synthetic test: calling recognize()");
                recognizer.recognize(ink)
                        .addOnSuccessListener(new OnSuccessListener<Object>() {
                            @Override
                            public void onSuccess(Object result) {
                                Log.d("InkRec", "Synthetic recognition success: " + (result == null ? "<null>" : result.toString()));
                            }
                        })
                        .addOnFailureListener(new OnFailureListener() {
                            @Override
                            public void onFailure(Exception e) {
                                Log.e("InkRec", "Synthetic recognition failure", e);
                            }
                        });
            });
        } catch (Exception e) {
            Log.e("InkRec", "Synthetic test build failed", e);
        }
    }

    // Optional helper: probe model-download related classes and log their methods (reflection)
    public void probeModelDownloadApis() {
        String[] probeClasses = new String[]{
                "com.google.mlkit.common.modeldownload.ModelDownloader",
                "com.google.mlkit.common.modeldownload.ModelDownloadConditions",
                "com.google.mlkit.common.modeldownload.ModelDownloadConditions$Builder",
                "com.google.mlkit.common.mdd.MddModelManager",
                "com.google.mlkit.common.modeldownload.internal.MddModelManager"
        };
        try {
            DigitalInkRecognitionModelIdentifier mid = DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US");
            DigitalInkRecognitionModel model = DigitalInkRecognitionModel.builder(mid).build();
            for (String clsName : probeClasses) {
                try {
                    Class<?> pc = Class.forName(clsName);
                    Method[] methods = pc.getDeclaredMethods();
                    StringBuilder sb = new StringBuilder();
                    for (Method m : methods) sb.append(m.getName()).append(',');
                    Log.d("InkRec", "Probe class " + clsName + " methods: " + sb.toString());
                    for (Method m : methods) {
                        String mn = m.getName().toLowerCase();
                        if (mn.contains("downloadedfiles") || mn.contains("getdownload") || mn.contains("getdownloaded")) {
                            try {
                                Object inst = null;
                                try {
                                    Method gi = pc.getMethod("getInstance");
                                    inst = gi.invoke(null);
                                } catch (NoSuchMethodException ignored) {}
                                Object res = null;
                                if (inst != null) {
                                    Class<?>[] params = m.getParameterTypes();
                                    if (params.length == 1) {
                                        res = m.invoke(inst, model);
                                    } else if (params.length == 0) {
                                        res = m.invoke(inst);
                                    }
                                }
                                Log.d("InkRec", "Invoked " + clsName + "." + m.getName() + " => " + (res == null ? "null" : res.toString()));
                            } catch (Exception ie) {
                                Log.w("InkRec", "Invocation failed for " + m.getName(), ie);
                            }
                        }
                    }
                } catch (ClassNotFoundException cnf) {
                    Log.d("InkRec", "Probe class not present: " + clsName);
                }
            }
        } catch (Exception e) {
            Log.w("InkRec", "Startup model probe failed", e);
        }
    }
}
