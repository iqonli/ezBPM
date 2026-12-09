package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

/** UI prototype only. No tempo estimator, decoder, audio renderer or playback clock. */
public class MainActivity extends Activity {
    private static final int BG = 0xFFF9F9F9, WHITE = Color.WHITE;
    private static final int FG = 0xFF333333, MUTED = 0xFF777777;
    private static final int BLUE = 0xFF1976D2, ACCENT = 0xFF2196F3;
    private static final int LINE = 0xFFE7E7E7;
    private final ArrayList<CardItem> cards = new ArrayList<>();
    private final String[] samples = {"Kick", "Snare", "Closed hat", "Open hat", "Clap", "Rim", "Tom", "Shaker"};
    private long nextId = 1;
    private boolean drumPage, swing, locked, playing;
    private int importing = -1, taps;
    private Double stableBpm;
    private FrameLayout pageHost;
    private LinearLayout root;
    private TextView[] tabs = new TextView[2];
    private View[] indicators = new View[2];
    private TextView tapValue;
    private BeatMarks beatMarks;
    private RecyclerView list;
    private CardAdapter adapter;
    private Button renderButton, playButton;
    private final Button[] sampleButtons = new Button[8];
    private ImageButton addButton;

    private static class CardItem {
        long id;
        boolean play;
        int sample = 0;
        boolean block;
        String unit = "BPM", value = "110.12", numerator = "1", denominator = "1";
        CardItem(long id, boolean play) { this.id = id; this.play = play; }
        Bundle save() {
            Bundle b = new Bundle();
            b.putLong("id", id); b.putBoolean("play", play); b.putInt("sample", sample);
            b.putBoolean("block", block); b.putString("unit", unit); b.putString("value", value);
            b.putString("n", numerator); b.putString("d", denominator); return b;
        }
        static CardItem restore(Bundle b) {
            CardItem c = new CardItem(b.getLong("id"), b.getBoolean("play"));
            c.sample = b.getInt("sample"); c.block = b.getBoolean("block");
            c.unit = b.getString("unit", "BPM"); c.value = b.getString("value", "110.12");
            c.numerator = b.getString("n", "1"); c.denominator = b.getString("d", "1"); return c;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) {
            cards.add(new CardItem(nextId++, true));
            CardItem wait = new CardItem(nextId++, false); wait.denominator = "3"; cards.add(wait);
            CardItem second = new CardItem(nextId++, true); second.sample = 2; cards.add(second);
            CardItem rest = new CardItem(nextId++, false); rest.numerator = "2"; rest.denominator = "3"; cards.add(rest);
        } else {
            drumPage = state.getBoolean("drum"); swing = state.getBoolean("swing");
            locked = state.getBoolean("locked"); playing = state.getBoolean("playing"); taps = state.getInt("taps");
            importing = state.getInt("importing", -1); nextId = state.getLong("nextId");
            if (state.containsKey("bpm")) stableBpm = state.getDouble("bpm");
            String[] savedSamples = state.getStringArray("samples");
            if (savedSamples != null) System.arraycopy(savedSamples, 0, samples, 0, 8);
            ArrayList<Bundle> saved = state.getParcelableArrayList("cards");
            if (saved != null) for (Bundle b : saved) cards.add(CardItem.restore(b));
        }
        getWindow().setStatusBarColor(BLUE);
        getWindow().setNavigationBarColor(BLUE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        buildScreen();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("drum", drumPage); out.putBoolean("swing", swing); out.putBoolean("locked", locked);
        out.putBoolean("playing", playing); out.putInt("taps", taps); out.putLong("nextId", nextId);
        out.putInt("importing", importing); out.putStringArray("samples", samples);
        if (stableBpm != null) out.putDouble("bpm", stableBpm);
        ArrayList<Bundle> saved = new ArrayList<>(); for (CardItem c : cards) saved.add(c.save());
        out.putParcelableArrayList("cards", saved);
    }

    private boolean compact() { return getResources().getConfiguration().screenHeightDp < 480; }

    private void buildScreen() {
        root = column(); root.setBackgroundColor(BG); root.setFocusableInTouchMode(true);
        int barHeight = compact() ? 48 : 56;
        LinearLayout bar = row(); bar.setPadding(dp(20), 0, dp(12), 0); bar.setBackgroundColor(0xFFFAFAFA);
        bar.addView(label("ezBPM", 21, FG), lp(0, barHeight, 1));
        root.addView(bar, lp(-1, barHeight));
        LinearLayout tabBar = row(); tabBar.setBackgroundColor(WHITE); tabBar.setElevation(dp(2));
        for (int i = 0; i < 2; i++) {
            final int index = i;
            LinearLayout cell = column(); cell.setBackgroundResource(selectable());
            tabs[i] = label(i == 0 ? "点击测速" : "鼓机", 14, MUTED);
            tabs[i].setGravity(Gravity.CENTER); tabs[i].setTypeface(Typeface.create("sans-serif-medium", 0));
            cell.addView(tabs[i], lp(-1, 0, 1));
            indicators[i] = new View(this); cell.addView(indicators[i], lp(-1, 3));
            cell.setOnClickListener(v -> { if (drumPage != (index == 1)) { clearInput(); drumPage = index == 1; renderPage(); } });
            tabBar.addView(cell, lp(0, 48, 1));
        }
        root.addView(tabBar, lp(-1, 48));
        pageHost = new FrameLayout(this); root.addView(pageHost, lp(-1, 0, 1));
        setContentView(root); root.requestFocus(); renderPage();
    }

    private void renderPage() {
        pageHost.removeAllViews(); tapValue = null; beatMarks = null;
        for (int i = 0; i < 2; i++) {
            boolean active = drumPage == (i == 1);
            tabs[i].setTextColor(active ? BLUE : MUTED);
            indicators[i].setBackgroundColor(active ? ACCENT : Color.TRANSPARENT);
        }
        if (drumPage) buildDrum(); else buildTap();
    }

    private void buildTap() {
        FrameLayout tapSurface = new FrameLayout(this);
        tapSurface.setBackground(new RippleDrawable(ColorStateList.valueOf(0x182196F3), null, shape(WHITE, 0)));
        tapSurface.setContentDescription("点击测速区域");
        pageHost.addView(tapSurface, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout center = column(); center.setGravity(Gravity.CENTER);
        tapValue = label(stableBpm == null ? "TAP" : format(stableBpm), 88, FG);
        tapValue.setTypeface(Typeface.create("sans-serif-light", 0)); tapValue.setGravity(Gravity.CENTER);
        tapValue.setAutoSizeTextTypeUniformWithConfiguration(32, 88, 1, TypedValue.COMPLEX_UNIT_SP);
        center.addView(tapValue, lp(-1, compact() ? 80 : 116));
        beatMarks = new BeatMarks(this);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -1);
        cp.setMargins(dp(24), 0, dp(24), dp(88)); tapSurface.addView(center, cp);
        tapSurface.setOnClickListener(v -> {
            taps++; beatMarks.invalidate();
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        });

        LinearLayout dock = column(); dock.setPadding(dp(12), dp(8), dp(12), dp(8));
        dock.setBackground(shape(WHITE, 4)); dock.setElevation(dp(4));
        LinearLayout first = row();
        Button mode = button(swing ? "Swing" : "Normal", false); swap(mode);
        first.addView(mode, lp(0, 48, 1));
        Button reset = textButton("Reset"); first.addView(reset, lp(80, 48)); dock.addView(first);
        mode.setOnClickListener(v -> { swing = !swing; mode.setText(swing ? "Swing" : "Normal"); swap(mode); });
        reset.setOnClickListener(v -> { taps = 0; setTapResult(null); beatMarks.invalidate(); });
        LinearLayout scale = row();
        Button half = textButton("× 0.5"), twice = textButton("× 2");
        first.removeView(mode);first.removeView(reset);
        first.addView(half,lp(0,48,1));first.addView(twice,lp(0,48,1));first.addView(mode,lp(0,48,1.5f));first.addView(reset,lp(0,48,1));
        half.setOnClickListener(v -> { if (stableBpm != null) setTapResult(stableBpm * .5); });
        twice.setOnClickListener(v -> { if (stableBpm != null) setTapResult(stableBpm * 2); });
        FrameLayout.LayoutParams d = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        d.setMargins(dp(20), 0, dp(20), dp(20)); tapSurface.addView(dock, d);
    }

    public void setTapResult(Double bpm) {
        stableBpm = bpm != null && Double.isFinite(bpm) && bpm > 0 ? bpm : null;
        if (tapValue != null) tapValue.setText(stableBpm == null ? "TAP" : format(stableBpm));
    }

    private class BeatMarks extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        BeatMarks(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas canvas) {
            float step = getWidth() / 12f;
            for (int i = 0; i < 12; i++) {
                paint.setColor(taps > 0 && i == (taps - 1) % 12 ? BLUE : 0xFFDDDDDD);
                float height = dp(i % 3 == 0 ? 14 : 7);
                canvas.drawRoundRect(i * step + dp(5), (getHeight() - height) / 2f,
                        (i + 1) * step - dp(5), (getHeight() + height) / 2f, dp(2), dp(2), paint);
            }
        }
    }

    private void buildDrum() {
        LinearLayout body = column(); pageHost.addView(body, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout strip = compact() ? row() : column();
        strip.setBackgroundColor(WHITE); body.addView(strip); dragTargets=strip;
        LinearLayout bank = column(); bank.setPadding(dp(12), dp(10), dp(12), dp(8)); bank.setBackgroundColor(WHITE);
        TextView bankTitle = label("音色", 13, MUTED); bankTitle.setPadding(dp(4), 0, 0, 0);
        bank.addView(bankTitle, lp(-1, 24));
        LinearLayout sampleRow = row();
        for (int i = 0; i < 8; i++) {
            final int sample = i;
            Button b = button(String.valueOf(i + 1), false); sampleButtons[i] = b; b.setTextSize(17); b.setPadding(0, 0, 0, 0);
            b.setContentDescription("音色 " + (i + 1) + "，" + samples[i] + "，点击加载音频");
            sampleRow.addView(b, lp(0, 48, 1)); b.setOnClickListener(v -> { if (editable()) chooseSampleFile(sample); });
        }
        bank.addView(sampleRow); strip.addView(bank, compact() ? lp(0, -2, 1) : lp(-1, -2));
        if (!compact()) divider(strip);

        LinearLayout transport = column(); transport.setPadding(dp(12), dp(8), dp(12), dp(10)); transport.setBackgroundColor(WHITE);
        LinearLayout controls = row();
        renderButton = button(locked ? "锁定" : "热渲染", false); swap(renderButton);
        controls.addView(renderButton, lp(0, 48, 1));
        playButton = button(playing ? "暂停" : "Play loop", true); playIcon(playButton);
        controls.addView(playButton, lp(0, 48, 1)); transport.addView(controls);
        strip.addView(transport, compact() ? lp(0, -2, 1) : lp(-1, -2));
        renderButton.setOnClickListener(v -> {
            if (playing) return;
            locked = !locked; renderButton.setText(locked ? "锁定" : "热渲染"); swap(renderButton); updatePlayback();
        });
        playButton.setOnClickListener(v -> { clearInput(); playing = !playing; updatePlayback(); adapter.notifyDataSetChanged(); });

        FrameLayout editor = new FrameLayout(this); body.addView(editor, lp(-1, 0, 1));
        list = new RecyclerView(this); list.setLayoutManager(new LinearLayoutManager(this));
        list.setClipToPadding(false); list.setPadding(dp(12), dp(12), dp(12), dp(88));
        adapter = new CardAdapter(); list.setAdapter(adapter);
        editor.addView(list, new FrameLayout.LayoutParams(-1, -1));
        androidx.recyclerview.widget.DefaultItemAnimator motion = new androidx.recyclerview.widget.DefaultItemAnimator();
        motion.setSupportsChangeAnimations(false); motion.setMoveDuration(140);
        list.setItemAnimator(motion);
        addButton = new ImageButton(this); addButton.setImageResource(R.drawable.ic_add);
        addButton.setImageTintList(ColorStateList.valueOf(WHITE)); addButton.setContentDescription("在底部添加卡片");
        GradientDrawable circle = shape(ACCENT, 28);
        addButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), circle, null));
        addButton.setElevation(dp(6)); addButton.setOnClickListener(v -> showAdd());
        FrameLayout.LayoutParams fab = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        fab.setMargins(0, 0, dp(20), dp(20)); editor.addView(addButton, fab);
        updatePlayback();
    }

    private boolean editable() { return !(locked && playing); }
    private void updatePlayback() {
        playButton.setText(playing ? "暂停" : "Play loop"); playIcon(playButton);
        renderButton.setEnabled(!playing);
        for (Button sample : sampleButtons) sample.setEnabled(editable());
        addButton.setEnabled(editable()); addButton.setAlpha(editable() ? 1f : .4f);
    }

    private class CardHolder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final LinearLayout content;
        final TextView watermark;
        final ImageButton drag;
        CardHolder(FrameLayout card, LinearLayout content, TextView watermark, ImageButton drag) {
            super(card); this.card = card; this.content = content; this.watermark = watermark; this.drag = drag;
        }
    }
    private class CardAdapter extends RecyclerView.Adapter<CardHolder> {
        CardAdapter() { setHasStableIds(true); }
        @Override public long getItemId(int p) { return cards.get(p).id; }
        @Override public int getItemCount() { return cards.size(); }
        @Override public CardHolder onCreateViewHolder(ViewGroup parent, int type) {
            FrameLayout card = new FrameLayout(MainActivity.this);
            card.setBackground(shape(WHITE, 4)); card.setElevation(dp(1));
            card.setClipToOutline(true);
            RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, -2); p.bottomMargin = dp(12);
            card.setLayoutParams(p);

            // Decorative type is behind the controls and excluded from accessibility reading.
            TextView watermark = label("", 64, 0xFFEEEEEE);
            watermark.setTypeface(Typeface.create("sans-serif", 0));
            watermark.setLetterSpacing(-.04f); watermark.setIncludeFontPadding(false);
            watermark.setGravity(Gravity.TOP | Gravity.START);
            watermark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-1, dp(76), Gravity.TOP);
            wp.setMargins(dp(48), 0, dp(8), dp(3)); card.addView(watermark, wp);

            ImageButton drag = new ImageButton(MainActivity.this);
            drag.setImageResource(R.drawable.ic_drag); drag.setImageTintList(ColorStateList.valueOf(0xFFBBBBBB));
            drag.setBackgroundResource(selectable()); drag.setPadding(dp(10), 0, dp(10), 0);
            FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(40), -1, Gravity.START);
            card.addView(drag, gp);

            LinearLayout content = column();
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -2);
            cp.setMargins(dp(48), dp(64), dp(10), dp(8)); card.addView(content, cp);
            return new CardHolder(card, content, watermark, drag);
        }
        @Override public void onBindViewHolder(CardHolder h, int p) {
            h.content.removeAllViews(); CardItem item = cards.get(p);
            h.watermark.setText(item.play ? "PLAY" : "WAIT");
            h.drag.setContentDescription((item.play ? "PLAY" : "WAIT") + "，卡片 " + item.id);
            installDrag(h);
            if (item.play) buildPlay(h.content, item); else buildWait(h.content, item);
            enableTree(h.card, editable()); h.card.setAlpha(item.id == draggedId ? 0f : (editable() ? 1f : .55f));
        }
    }

    private static final long NO_CARD = -1;
    private long draggedId = NO_CARD;
    private CardHolder pendingDrag;
    private android.widget.ImageView ghost, fabGhost;
    private LinearLayout dropPanel;
    private View dragTargets;
    private final Rect targetBounds = new Rect(), listBounds = new Rect();
    private final int[] overlayOrigin = new int[2];
    private float downX, downY, pointerX, pointerY, grabX, grabY;
    private int direction, hoverAction;
    private boolean returning;
    private FrameLayout overlay;
    private long lastDragFrame;
    private float scrollRemainder;
    private final int[] screenPosition = new int[2];

    private void installDrag(CardHolder holder) {
        holder.drag.setOnTouchListener((v, e) -> {
            if(e.getActionMasked() != MotionEvent.ACTION_DOWN || !editable() || returning) return false;
            pendingDrag = holder; downX = pointerX = e.getRawX(); downY = pointerY = e.getRawY();
            list.getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        });
    }
    private int draggedPosition() {
        for(int i=0;i<cards.size();i++) if(cards.get(i).id==draggedId) return i;
        return -1;
    }
    private android.widget.ImageView snapshot(View view, float elevation) {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(view.getWidth(), view.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        android.widget.ImageView image = new android.widget.ImageView(this); image.setImageBitmap(bitmap);
        int[] position = new int[2]; view.getLocationOnScreen(position);
        overlay.addView(image, new FrameLayout.LayoutParams(view.getWidth(),view.getHeight()));
        image.setX(position[0]-overlayOrigin[0]); image.setY(position[1]-overlayOrigin[1]); image.setElevation(elevation);
        return image;
    }
    private void beginDrag() {
        CardHolder holder=pendingDrag; pendingDrag=null;
        int position=holder.getBindingAdapterPosition();
        if(position<0 || holder.card.getWidth()==0 || holder.card.getHeight()==0) return;
        clearInput(); list.stopScroll();
        draggedId=cards.get(position).id;
        overlay=(FrameLayout)getWindow().getDecorView(); overlay.getLocationOnScreen(overlayOrigin);
        int[] location=new int[2]; holder.card.getLocationOnScreen(location);
        grabX=downX-location[0]; grabY=downY-location[1];
        ghost=snapshot(holder.card,dp(24)); holder.card.setAlpha(0);
        fabGhost=snapshot(addButton,dp(40)); addButton.setVisibility(View.INVISIBLE);
        holder.drag.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        direction=0; hoverAction=0; lastDragFrame=android.os.SystemClock.uptimeMillis();scrollRemainder=0;list.postOnAnimation(dragFrame);
    }
    private final Runnable dragFrame = new Runnable() {
        @Override public void run() {
            if(draggedId==NO_CARD || returning || ghost==null) return;
            long now=android.os.SystemClock.uptimeMillis();
            float elapsed=Math.min(0.05f,(now-lastDragFrame)/1000f);lastDragFrame=now;
            overlay.getLocationOnScreen(overlayOrigin);
            ghost.setX(pointerX-grabX-overlayOrigin[0]); ghost.setY(pointerY-grabY-overlayOrigin[1]);
            screenBounds(dragTargets,targetBounds); screenBounds(list,listBounds);
            int action=targetBounds.contains((int)pointerX,(int)pointerY) ? (pointerX<targetBounds.centerX()?1:2) : 0;
            updateDropPanel(action);
            if(action==0 && pointerX>=listBounds.left && pointerX<=listBounds.right) {
                float edge=dp(64), speed=0;
                if(pointerY<listBounds.top+edge) speed=-Math.min(1,(listBounds.top+edge-pointerY)/edge);
                else if(pointerY>listBounds.bottom-edge) speed=Math.min(1,(pointerY-listBounds.bottom+edge)/edge);
                if(speed==0)scrollRemainder=0;
                else scrollRemainder+=speed*dp(420)*elapsed;
                int scroll=(int)scrollRemainder;scrollRemainder-=scroll;
                if(scroll!=0) {list.scrollBy(0,scroll);direction=scroll<0?-1:1;}
                reorderAtMidpoint();
            }
            hideDraggedSlot(); list.postOnAnimation(this);
        }
    };
    private void hideDraggedSlot() {
        for(int i=0;i<list.getChildCount();i++) {
            RecyclerView.ViewHolder holder=list.getChildViewHolder(list.getChildAt(i));
            holder.itemView.setAlpha(holder.getItemId()==draggedId?0f:(editable()?1f:.55f));
        }
    }
    private void screenBounds(View view,Rect bounds) {
        view.getLocationOnScreen(screenPosition);
        bounds.set(screenPosition[0],screenPosition[1],screenPosition[0]+view.getWidth(),screenPosition[1]+view.getHeight());
    }
    private void reorderAtMidpoint() {
        if(direction==0 || list.isComputingLayout() || list.hasPendingAdapterUpdates()) return;
        int from=draggedPosition(), target=from;
        if(from<0)return;
        float centre=pointerY-grabY-listBounds.top+ghost.getHeight()/2f;
        // Compute one insertion position per frame, even when the finger skips several cards.
        for(int next=from+direction;next>=0&&next<cards.size();next+=direction) {
            View neighbour=list.getLayoutManager().findViewByPosition(next);
            if(neighbour==null)break;
            float middle=(neighbour.getTop()+neighbour.getBottom())/2f;
            if(direction>0?centre>middle+dp(8):centre<middle-dp(8))target=next;
            else break;
        }
        if(target!=from){CardItem item=cards.remove(from);cards.add(target,item);adapter.notifyItemMoved(from,target);}
    }
    private void updateDropPanel(int action) {
        if(action!=0 && dropPanel==null) {
            dropPanel=row();
            for(int i=0;i<2;i++) {
                android.widget.ImageView icon=new android.widget.ImageView(MainActivity.this);
                icon.setImageResource(i==0?R.drawable.ic_delete:R.drawable.ic_copy);
                icon.setImageTintList(ColorStateList.valueOf(WHITE));
                icon.setBackgroundColor(i==0?0xFFD32F2F:BLUE);
                icon.setPadding(dp(32),dp(16),dp(32),dp(16));dropPanel.addView(icon,lp(0,-1,1));
            }
            int[] host=new int[2];pageHost.getLocationOnScreen(host);
            FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(targetBounds.width(),targetBounds.height(),Gravity.TOP|Gravity.START);
            params.leftMargin=targetBounds.left-host[0];params.topMargin=targetBounds.top-host[1];
            pageHost.addView(dropPanel,params);
        }
        if(dropPanel!=null) {
            dropPanel.setVisibility(action==0?View.GONE:View.VISIBLE);
            for(int i=0;i<2;i++) dropPanel.getChildAt(i).setAlpha(action==i+1?1f:.75f);
        }
        if(action!=hoverAction && action!=0) ghost.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        hoverAction=action;
    }
    private void finishDrag(boolean cancelled) {
        list.removeCallbacks(dragFrame); returning=true;
        screenBounds(dragTargets,targetBounds);
        final int action=cancelled?0:(targetBounds.contains((int)pointerX,(int)pointerY)?(pointerX<targetBounds.centerX()?1:2):0);
        if(dropPanel!=null) dropPanel.setVisibility(View.GONE);
        int index=draggedPosition();
        View slot=index<0?null:list.getLayoutManager().findViewByPosition(index);
        Runnable complete=()->{
            int current=draggedPosition();
            if(current>=0 && action==1) {cards.remove(current);adapter.notifyItemRemoved(current);}
            else if(current>=0 && action==2) {
                View anchor=list.getLayoutManager().findViewByPosition(current);
                int top=anchor==null?0:anchor.getTop()-list.getPaddingTop();
                CardItem copy=CardItem.restore(cards.get(current).save());copy.id=nextId++;
                cards.add(copy);adapter.notifyItemInserted(cards.size()-1);
                ((LinearLayoutManager)list.getLayoutManager()).scrollToPositionWithOffset(current,top);
            }
            clearDragViews();
        };
        if(!cancelled && action!=1 && slot!=null) {
            int[] position=new int[2];slot.getLocationOnScreen(position);
            ghost.animate().x(position[0]-overlayOrigin[0]).y(position[1]-overlayOrigin[1]).setDuration(140).withEndAction(complete).start();
        } else complete.run();
    }
    private void clearDragViews() {
        list.removeCallbacks(dragFrame);
        if(ghost!=null){ghost.animate().cancel();((ViewGroup)ghost.getParent()).removeView(ghost);ghost.setImageDrawable(null);}
        if(fabGhost!=null){((ViewGroup)fabGhost.getParent()).removeView(fabGhost);fabGhost.setImageDrawable(null);}
        if(dropPanel!=null)pageHost.removeView(dropPanel);
        ghost=null;fabGhost=null;dropPanel=null;draggedId=NO_CARD;pendingDrag=null;returning=false;hoverAction=0;
        addButton.setVisibility(View.VISIBLE);hideDraggedSlot();
        list.getParent().requestDisallowInterceptTouchEvent(false);
    }
    @Override protected void onPause() {
        if(ghost!=null)clearDragViews();
        pendingDrag=null;super.onPause();
    }

    private void buildPlay(LinearLayout card, CardItem item) {
        LinearLayout samplesRow=column(); ArrayList<Button> choices=new ArrayList<>();
        for(int y=0;y<2;y++) {
            LinearLayout line=row();
            for(int x=0;x<4;x++) {
                final int n=y*4+x; Button b=button(""+(n+1),item.sample==n);
                choices.add(b); line.addView(b,lp(0,48,1));
                b.setOnClickListener(v->{
                    if(!editable())return; item.sample=n;
                    for(int i=0;i<choices.size();i++){
                        Button choice=choices.get(i);boolean selected=i==n;
                        choice.setTextColor(selected?WHITE:FG);
                        choice.setBackgroundTintList(ColorStateList.valueOf(selected?ACCENT:0xFFEEEEEE));
                    }
                });
            }
            samplesRow.addView(line);
        }
        LinearLayout controls=row(); controls.addView(samplesRow,lp(0,-2,1));
        Button mode=textButton(item.block?"BLOCK":"AWAIT");swap(mode);
        mode.setOnClickListener(v->{if(!editable())return;item.block=!item.block;mode.setText(item.block?"BLOCK":"AWAIT");swap(mode);});
        LinearLayout right=column();right.setGravity(Gravity.BOTTOM);right.addView(mode,lp(-1,48));
        controls.addView(right,lp(108,96));card.addView(controls);
    }
    private void updateSampleSelection(CardItem item, ArrayList<Button> choices, ArrayList<View> marks) {
        for (int i = 0; i < choices.size(); i++) {
            boolean selected = item.sample == i;
            choices.get(i).setTextColor(selected ? BLUE : MUTED);
            choices.get(i).setTypeface(Typeface.create(selected ? "sans-serif-medium" : "sans-serif", 0));
            choices.get(i).setSelected(selected);
            marks.get(i).setBackgroundColor(selected ? ACCENT : Color.TRANSPARENT);
        }
    }

    private void buildWait(LinearLayout card, CardItem item) {
        LinearLayout r = row(); r.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        EditText value = input(item.value, "速度或毫秒值"); value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        r.addView(value, lp(100, 48));
        Button unit = textButton(item.unit); unit.setPadding(dp(8), 0, dp(4), 0); swap(unit);
        r.addView(unit, lp(84, 48)); card.addView(r);
        LinearLayout fraction = row(); fraction.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        EditText numerator = input(item.numerator, "分子"), denominator = input(item.denominator, "分母");
        fraction.addView(numerator, lp(54, 44));
        TextView slash = label("/", 18, MUTED); slash.setGravity(Gravity.CENTER); fraction.addView(slash, lp(18, 44));
        fraction.addView(denominator, lp(54, 44)); card.addView(fraction, lp(-1, 44));
        TextView result = label("", 13, MUTED); result.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        card.addView(result, lp(-1, 28)); waitResult(item, result);
        watch(value, s -> { item.value = s; waitResult(item, result); });
        watch(numerator, s -> { item.numerator = s; waitResult(item, result); });
        watch(denominator, s -> { item.denominator = s; waitResult(item, result); });
        unit.setOnClickListener(v -> {
            if (!editable()) return;
            item.unit = item.unit.equals("BPM") ? "ms" : "BPM"; unit.setText(item.unit); swap(unit); waitResult(item, result);
        });
    }

    private void waitResult(CardItem item, TextView output) {
        double v = number(item.value), n = number(item.numerator), d = number(item.denominator);
        double ms = (item.unit.equals("BPM") ? 60000 / v : v) * n / d;
        output.setText(v > 0 && n >= 0 && d > 0 && Double.isFinite(ms) ? "= " + format(ms) + " ms" : "= — ms");
    }
    private double number(String s) { try { return Double.parseDouble(s); } catch (Exception e) { return Double.NaN; } }
    private String format(double d) { return String.format(Locale.US, "%.2f", d); }
    private void enableTree(View v, boolean enabled) {
        v.setEnabled(enabled);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) enableTree(((ViewGroup) v).getChildAt(i), enabled);
    }
    private void cardActions(CardHolder h) {
        int p = h.getBindingAdapterPosition(); if (p < 0 || !editable()) return;
        new AlertDialog.Builder(this).setTitle(cards.get(p).play ? "PLAY" : "WAIT")
                .setItems(new String[]{"上移", "下移", "删除"}, (d, action) -> {
                    int current = h.getBindingAdapterPosition(); if (current < 0 || !editable()) return;
                    if (action == 2) { cards.remove(current); adapter.notifyItemRemoved(current); }
                    else { int target = current + (action == 0 ? -1 : 1); if (target >= 0 && target < cards.size()) { Collections.swap(cards, current, target); adapter.notifyItemMoved(current, target); } }
                }).show();
    }
    private void showAdd() {
        if (!editable()) return;
        new AlertDialog.Builder(this).setTitle("添加")
                .setItems(new String[]{"PLAY", "WAIT"}, (d, which) -> {
                    if (!editable()) return;
                    cards.add(new CardItem(nextId++, which == 0)); adapter.notifyItemInserted(cards.size() - 1);
                    list.smoothScrollToPosition(cards.size() - 1);
                }).show();
    }
    private void chooseSampleFile(int sample) {
        importing = sample;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(intent, 100); }
        catch (android.content.ActivityNotFoundException e) {
            importing = -1;
            new AlertDialog.Builder(this).setMessage("系统没有可用的文件选择器").setPositiveButton("确定", null).show();
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 100) return;
        int sample = importing; importing = -1;
        if (result != RESULT_OK || data == null || data.getData() == null || sample < 0 || sample > 7) return;
        Uri uri = data.getData(); String name = uri.getLastPathSegment();
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (RuntimeException ignored) { /* Providers may omit optional display-name metadata. */ }
        samples[sample] = name == null ? "音频 " + (sample + 1) : name;
        if (drumPage) renderPage();
    }

    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private LinearLayout.LayoutParams lp(int w, int h) { return lp(w, h, 0); }
    private LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w < 0 ? w : dp(w), h < 0 ? h : dp(h), weight); }
    private TextView label(String text, int size, int color) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL); return v;
    }
    private Button button(String text, boolean primary) {
        // Keep the platform Material button drawable, including its insets and ripple.
        Button b = new Button(this); b.setText(text); b.setAllCaps(false); b.setTextSize(14);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(dp(12), 0, dp(12), 0); b.setStateListAnimator(null); b.setElevation(0);
        b.setTextColor(primary ? WHITE : FG);
        b.setBackgroundTintList(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xFFE0E0E0, primary ? ACCENT : 0xFFEEEEEE}));
        return b;
    }
    private Button textButton(String text) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle); b.setText(text); b.setAllCaps(false);
        b.setTextSize(14); b.setTextColor(BLUE); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(8), 0, dp(8), 0); return b;
    }
    private void swap(Button b) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon(R.drawable.ic_swap_horiz, MUTED), null);
        b.setCompoundDrawablePadding(dp(4));
    }
    private void playIcon(Button b) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(playing ? R.drawable.ic_pause : R.drawable.ic_play, WHITE), null, null, null);
        b.setCompoundDrawablePadding(dp(4));
    }
    private Drawable icon(int resource, int color) { Drawable d = getDrawable(resource).mutate(); d.setTint(color); return d; }
    private GradientDrawable shape(int color, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d; }
    private void divider(LinearLayout parent) { View line = new View(this); line.setBackgroundColor(LINE); parent.addView(line, lp(-1, 1)); }
    private int selectable() { TypedValue v = new TypedValue(); getTheme().resolveAttribute(android.R.attr.selectableItemBackground, v, true); return v.resourceId; }
    private EditText input(String value, String description) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(value); e.setTextSize(16); e.setTextColor(FG);
        e.setGravity(Gravity.CENTER); e.setPadding(dp(3), 0, dp(3), 0); e.setSelectAllOnFocus(true);
        e.setContentDescription(description); e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_DONE) { clearInput(); return true; } return false; }); return e;
    }
    private interface Changed { void value(String s); }
    private void watch(EditText e, Changed changed) {
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { changed.value(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });
    }
    private void clearInput() {
        View v = getCurrentFocus(); if (v == null) return;
        v.clearFocus(); root.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if(returning) return true;
        if(pendingDrag!=null || draggedId!=NO_CARD) {
            int action=e.getActionMasked();
            float delta=e.getRawY()-pointerY;
            pointerX=e.getRawX();pointerY=e.getRawY();
            if(action==MotionEvent.ACTION_POINTER_DOWN || action==MotionEvent.ACTION_CANCEL) {
                if(ghost!=null) finishDrag(true);
                pendingDrag=null;list.getParent().requestDisallowInterceptTouchEvent(false);return true;
            }
            if(action==MotionEvent.ACTION_MOVE) {
                if(pendingDrag!=null && Math.hypot(pointerX-downX,pointerY-downY)>android.view.ViewConfiguration.get(this).getScaledTouchSlop()) {
                    MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    beginDrag();
                }
                if(Math.abs(delta)>1) direction=delta>0?1:-1;
                if(ghost!=null){
                    overlay.getLocationOnScreen(overlayOrigin);
                    ghost.setX(pointerX-grabX-overlayOrigin[0]);ghost.setY(pointerY-grabY-overlayOrigin[1]);
                }
                return true;
            }
            if(action==MotionEvent.ACTION_UP) {
                if(ghost!=null)finishDrag(false);
                else {if(pendingDrag!=null)pendingDrag.drag.setPressed(false);pendingDrag=null;list.getParent().requestDisallowInterceptTouchEvent(false);}
                return true;
            }
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && getCurrentFocus() instanceof EditText) {
            Rect r = new Rect(); getCurrentFocus().getGlobalVisibleRect(r);
            if (!r.contains((int) e.getRawX(), (int) e.getRawY())) clearInput();
        }
        return super.dispatchTouchEvent(e);
    }
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
