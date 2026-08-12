package mn.botbox.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    private EditText tokenInput, replyInput;
    private TextView status, log;
    private Button startButton, stopButton;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executor;
    private long offset = 0;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        SharedPreferences p = getSharedPreferences("botbox", MODE_PRIVATE);
        tokenInput.setText(p.getString("token", ""));
        replyInput.setText(p.getString("reply", "Сайн байна уу! BotBox ажиллаж байна 🤖"));
    }

    private void buildUi() {
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.rgb(16,16,26));

        TextView title = text("BotBox", 32, Color.WHITE);
        title.setTypeface(null, 1);
        root.addView(title);
        TextView sub = text("Telegram bot-оо утаснаасаа ажиллуул", 16, Color.rgb(180,180,200));
        root.addView(sub, margins(0, 4, 0, 22));

        status = text("● Зогссон", 16, Color.rgb(255,110,120));
        root.addView(status, margins(0,0,0,18));
        root.addView(label("BOT TOKEN"));
        tokenInput = input("123456:ABC...", true);
        root.addView(tokenInput, margins(0,6,0,16));
        root.addView(label("АВТОМАТ ХАРИУ"));
        replyInput = input("Хариу мессеж", false);
        replyInput.setMinLines(3);
        root.addView(replyInput, margins(0,6,0,16));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        startButton = button("▶ Ажиллуулах", Color.rgb(108,77,255));
        stopButton = button("■ Зогсоох", Color.rgb(65,65,82));
        stopButton.setEnabled(false);
        buttons.addView(startButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0, dp(52), 1);
        stopParams.setMargins(dp(10),0,0,0);
        buttons.addView(stopButton, stopParams);
        root.addView(buttons);

        TextView logTitle = label("ЛОГ");
        root.addView(logTitle, margins(0,22,0,6));
        log = text("Bot ажиллуулаагүй байна.", 14, Color.rgb(190,190,205));
        log.setBackgroundColor(Color.rgb(28,28,42));
        log.setPadding(dp(14),dp(14),dp(14),dp(14));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(log);
        root.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));

        startButton.setOnClickListener(v -> startBot());
        stopButton.setOnClickListener(v -> stopBot());
        setContentView(root);
    }

    private void startBot() {
        String token = tokenInput.getText().toString().trim();
        String reply = replyInput.getText().toString().trim();
        if (!token.matches("\\d{6,12}:[A-Za-z0-9_-]{20,}")) {
            Toast.makeText(this, "Bot token буруу байна", Toast.LENGTH_LONG).show(); return;
        }
        if (reply.isEmpty()) { Toast.makeText(this, "Хариу мессеж оруулна уу", Toast.LENGTH_LONG).show(); return; }
        getSharedPreferences("botbox", MODE_PRIVATE).edit().putString("token", token).putString("reply", reply).apply();
        running.set(true);
        startButton.setEnabled(false); stopButton.setEnabled(true);
        status.setText("● Ажиллаж байна"); status.setTextColor(Color.rgb(70,220,150));
        append("Bot эхэллээ. Мессеж хүлээж байна...");
        executor = Executors.newSingleThreadExecutor();
        executor.submit(() -> poll(token, reply));
    }

    private void stopBot() {
        running.set(false);
        if (executor != null) executor.shutdownNow();
        startButton.setEnabled(true); stopButton.setEnabled(false);
        status.setText("● Зогссон"); status.setTextColor(Color.rgb(255,110,120));
        append("Bot зогслоо.");
    }

    private void poll(String token, String reply) {
        while (running.get()) {
            try {
                JSONObject result = request("https://api.telegram.org/bot" + token + "/getUpdates?timeout=20&offset=" + offset, null);
                if (!result.optBoolean("ok")) throw new IOException("Telegram token зөвшөөрсөнгүй");
                JSONArray updates = result.getJSONArray("result");
                for (int i=0; i<updates.length(); i++) {
                    JSONObject update = updates.getJSONObject(i);
                    offset = update.getLong("update_id") + 1;
                    JSONObject message = update.optJSONObject("message");
                    if (message == null || !message.has("text")) continue;
                    long chatId = message.getJSONObject("chat").getLong("id");
                    String incoming = message.optString("text", "");
                    append("Ирсэн: " + incoming);
                    String body = "chat_id=" + URLEncoder.encode(String.valueOf(chatId), "UTF-8") +
                            "&text=" + URLEncoder.encode(reply, "UTF-8");
                    request("https://api.telegram.org/bot" + token + "/sendMessage", body);
                    append("Хариу илгээлээ ✓");
                }
            } catch (Exception e) {
                if (running.get()) { append("Алдаа: " + safeError(e)); sleep(); }
            }
        }
    }

    private JSONObject request(String urlText, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlText).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        if (body != null) {
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            try(OutputStream os=c.getOutputStream()){ os.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        StringBuilder s = new StringBuilder();
        try(BufferedReader br=new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))){
            String line; while((line=br.readLine())!=null) s.append(line);
        }
        return new JSONObject(s.toString());
    }

    private String safeError(Exception e) {
        String m = e.getMessage();
        if (m == null || m.contains("api.telegram.org/bot")) return "Сүлжээ эсвэл token-оо шалгана уу";
        return m;
    }
    private void sleep(){ try { Thread.sleep(3000); } catch (InterruptedException ignored) {} }
    private void append(String s){ runOnUiThread(() -> log.setText(s + "\n" + log.getText())); }
    @Override protected void onDestroy(){ stopBot(); super.onDestroy(); }

    private TextView text(String s,int size,int color){ TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);return v; }
    private TextView label(String s){ TextView v=text(s,12,Color.rgb(150,145,185));v.setTypeface(null,1);return v; }
    private EditText input(String hint, boolean password){ EditText e=new EditText(this);e.setHint(hint);e.setTextColor(Color.WHITE);e.setHintTextColor(Color.rgb(100,100,120));e.setBackgroundColor(Color.rgb(28,28,42));e.setPadding(dp(14),dp(10),dp(14),dp(10)); if(password)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);return e; }
    private Button button(String s,int color){ Button b=new Button(this);b.setText(s);b.setTextColor(Color.WHITE);b.setBackgroundColor(color);return b; }
    private LinearLayout.LayoutParams margins(int l,int t,int r,int b){ LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(dp(l),dp(t),dp(r),dp(b));return p; }
    private int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }
}
