package com.iqonli.ezbpm;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import androidx.recyclerview.widget.RecyclerView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** UI regressions for the real Android event dispatcher. Run by BackendInstrumentation. */
final class EditorChecks {
    private final Instrumentation test;
    EditorChecks(Instrumentation test) { this.test = test; }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private Object field(MainActivity a, String name) {
        try { Field f=MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(a); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private void invoke(MainActivity a, String name) {
        try { Method m=MainActivity.class.getDeclaredMethod(name); m.setAccessible(true); m.invoke(a); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private View description(View root, String name) {
        if (name.contentEquals(root.getContentDescription()==null?"":root.getContentDescription())) return root;
        if (root instanceof ViewGroup) for (int i=0;i<((ViewGroup)root).getChildCount();i++) {
            View found=description(((ViewGroup)root).getChildAt(i),name); if(found!=null)return found;
        }
        return null;
    }
    private AccessibilityNodeInfo node(String text, boolean clickable) throws Exception {
        long deadline=SystemClock.uptimeMillis()+5000;
        do {
            AccessibilityNodeInfo root=test.getUiAutomation().getRootInActiveWindow();
            if(root!=null) for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(text))
                if ((!clickable || n.isClickable()) && text.contentEquals(n.getText()==null?"":n.getText())) return n;
            Thread.sleep(50);
        } while(SystemClock.uptimeMillis()<deadline);
        throw new AssertionError("UI text missing: "+text);
    }
    private void click(String text) throws Exception {
        check(node(text,true).performAction(AccessibilityNodeInfo.ACTION_CLICK),"Cannot click "+text);
        test.waitForIdleSync();
    }
    @SuppressWarnings("unchecked") void run() throws Exception {
        String backup=ProjectStore.load(test.getTargetContext());
        MainActivity a=(MainActivity)test.startActivitySync(new android.content.Intent(test.getTargetContext(),MainActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            test.runOnMainSync(()->{
                check(a.getActionBar()!=null,"Native ActionBar missing");
                check(UiIcons.get(a,R.drawable.ic_settings)!=null,"System icon fallback failed");
                ArrayList<MainActivity.CardItem> cards=(ArrayList<MainActivity.CardItem>)field(a,"cards"); cards.clear();
                MainActivity.CardItem wait=new MainActivity.CardItem(5001,false);
                MainActivity.CardItem set=new MainActivity.CardItem(5002,false); set.set=true; set.name="tempo"; set.value="120";
                cards.add(wait); cards.add(set);
                try { Field page=MainActivity.class.getDeclaredField("drumPage");page.setAccessible(true);page.set(a,true); }
                catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                invoke(a,"renderPage");
            });
            test.waitForIdleSync();
            test.runOnMainSync(()->{
                ArrayList<MainActivity.CardItem> cards=(ArrayList<MainActivity.CardItem>)field(a,"cards");
                EditText input=(EditText)description(a.getWindow().getDecorView(),"速度或毫秒值");
                check(input!=null&&input.requestFocus(),"WAIT input missing or unfocusable");
                input.setText("tempo * 2");
                check("120".equals(cards.get(0).value),"Value applied before blur");
                invoke(a,"clearInput");
                check("tempo * 2".equals(cards.get(0).value),"Value not applied on blur");
                MainActivity.CardItem saved=MainActivity.CardItem.restore(cards.get(1).save());
                check(saved.set&&"tempo".equals(saved.name)&&"120".equals(saved.value),"SET Bundle roundtrip lost fields");
                try {
                    Method enter=MainActivity.class.getDeclaredMethod("enterMultiSelect",long.class);enter.setAccessible(true);enter.invoke(a,5001L);
                } catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
                invoke(a,"selectAllCards");
                Set<Long> selected=(Set<Long>)field(a,"selectedCardIds");
                check(selected.size()==2,"Select all did not select both cards");
                ImageButton[] buttons=(ImageButton[])field(a,"multiActionButtons");
                check("取消全选".contentEquals(buttons[3].getContentDescription()),"Deselect-all label missing");
                invoke(a,"selectAllCards");
                check(selected.isEmpty()&&(Boolean)field(a,"multiSelectMode"),"Deselect all exited selection mode");
            });
            test.waitForIdleSync();
            test.runOnMainSync(()->{
                RecyclerView list=(RecyclerView)field(a,"list");
                View card=list.findViewHolderForAdapterPosition(0).itemView;
                View input=description(card,"速度或毫秒值");
                int[] c=new int[2],p=new int[2];card.getLocationOnScreen(c);input.getLocationOnScreen(p);
                float x=p[0]-c[0]+input.getWidth()/2f,y=p[1]-c[1]+input.getHeight()/2f;
                long now=SystemClock.uptimeMillis();
                MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,x,y,0);
                MotionEvent up=MotionEvent.obtain(now,now+30,MotionEvent.ACTION_UP,x,y,0);
                card.dispatchTouchEvent(down);card.dispatchTouchEvent(up);down.recycle();up.recycle();
            });
            test.waitForIdleSync();
            test.runOnMainSync(()->{
                Set<Long> selected=(Set<Long>)field(a,"selectedCardIds");
                check(selected.contains(5001L),"Tapping child input did not select entire card");
                invoke(a,"selectAllCards"); invoke(a,"showBatchReplace");
            });
            test.waitForIdleSync();
            click("PLAY"); // switch the batch form to WAIT
            AccessibilityNodeInfo root=test.getUiAutomation().getRootInActiveWindow();
            ArrayList<AccessibilityNodeInfo> inputs=new ArrayList<>(); collectInputs(root,inputs);
            check(inputs.size()==6,"Expected matching and replacement WAIT fields");
            check(inputs.get(3).performAction(AccessibilityNodeInfo.ACTION_FOCUS),"Could not focus replacement value");
            Bundle text=new Bundle();text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"tempo + 10");
            check(inputs.get(3).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,text),"Could not edit replacement value");
            click("替换");
            test.runOnMainSync(()->{
                Set<Long> selected=(Set<Long>)field(a,"selectedCardIds");
                ArrayList<MainActivity.CardItem> cards=(ArrayList<MainActivity.CardItem>)field(a,"cards");
                check((Boolean)field(a,"multiSelectMode")&&selected.size()==2,"Batch replacement cleared selection");
                check("tempo + 10".equals(cards.get(0).value),"Batch replacement did not use latest input");
                invoke(a,"saveProjectNow");invoke(a,"loadProject");
                check(cards.get(1).set&&"tempo".equals(cards.get(1).name),"SET did not persist");
            });
            test.runOnMainSync(()->invoke(a,"exitMultiSelect"));test.waitForIdleSync();
            test.runOnMainSync(()->{
                View toggle=description(a.getWindow().getDecorView(),"SET，点击切换为SLIDE");
                check(toggle!=null,"SET mode toggle missing");toggle.performClick();
            });
            test.waitForIdleSync();
            test.runOnMainSync(()->{
                ArrayList<MainActivity.CardItem> cards=(ArrayList<MainActivity.CardItem>)field(a,"cards");
                MainActivity.CardItem item=cards.get(1);
                check(item.slide,"SET did not become SLIDE");
                EditText value=(EditText)description(a.getWindow().getDecorView(),"变量值 value");
                check(value!=null&&value.requestFocus(),"SLIDE value input missing");value.setText("100 + 20");
                invoke(a,"clearInput");check("100 + 20".equals(item.value),"Manual expression was collapsed");
                android.widget.SeekBar bar=findSeek(a.getWindow().getDecorView());
                check(bar!=null,"SLIDE SeekBar missing");check(bar.getProgress()==120,"Thumb not synchronized to expression");
                long now=SystemClock.uptimeMillis();float y=bar.getHeight()/2f;
                MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,bar.getWidth()*.55f,y,0);
                MotionEvent move=MotionEvent.obtain(now,now+20,MotionEvent.ACTION_MOVE,bar.getWidth()*.75f,y,0);
                MotionEvent up=MotionEvent.obtain(now,now+40,MotionEvent.ACTION_UP,bar.getWidth()*.75f,y,0);
                bar.dispatchTouchEvent(down);bar.dispatchTouchEvent(move);bar.dispatchTouchEvent(up);
                down.recycle();move.recycle();up.recycle();
                check(!"100 + 20".equals(item.value),"Dragging did not replace expression");
                check(Double.isFinite(Double.parseDouble(item.value)),"Dragged value is not a plain number");
                try {
                    Method undo=MainActivity.class.getDeclaredMethod("restoreHistory",boolean.class);undo.setAccessible(true);undo.invoke(a,false);
                } catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
                check("100 + 20".equals(cards.get(1).value),"One undo did not restore pre-gesture expression");
                MainActivity.CardItem copy=MainActivity.CardItem.restore(cards.get(1).save());
                check(copy.slide&&"200".equals(copy.max),"SLIDE Bundle fields lost");
                invoke(a,"saveProjectNow");invoke(a,"loadProject");
                check(cards.get(1).slide&&"100 + 20".equals(cards.get(1).value),"SLIDE project restore lost expression");
                AppMessages.error(a,"表达式不能除以零。");
            });
            node("错误",false);node("表达式不能除以零。",false);click("确定");
            // Android recreates an Activity even before the first BPM measurement.
            test.runOnMainSync(()->{
                try {
                    for(String name:new String[]{"stableBpm","displayBpm"}) {
                        Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(a,null);
                    }
                } catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
            });
            Instrumentation.ActivityMonitor monitor=test.addMonitor(MainActivity.class.getName(),null,false);
            try {
                test.runOnMainSync(a::recreate);
                android.app.Activity restored=test.waitForMonitorWithTimeout(monitor,10000);
                check(restored instanceof MainActivity,"Activity did not recover without a BPM reading");
                try {
                    test.waitForIdleSync();
                    test.runOnMainSync(()->{
                        check(field((MainActivity)restored,"displayBpm")==null,"Missing BPM was changed into a number");
                    });
                } finally { test.runOnMainSync(restored::finish); }
            } finally { test.removeMonitor(monitor); }

        } finally {
            test.runOnMainSync(()->{AppMessages.dismiss(a);a.finish();});test.waitForIdleSync();
            if(backup==null)ProjectStore.clear(test.getTargetContext());else ProjectStore.save(test.getTargetContext(),backup);
        }
    }
    private android.widget.SeekBar findSeek(View view) {
        if(view instanceof android.widget.SeekBar)return (android.widget.SeekBar)view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++) {
            android.widget.SeekBar found=findSeek(((ViewGroup)view).getChildAt(i));if(found!=null)return found;
        }
        return null;
    }
    private void collectInputs(AccessibilityNodeInfo n, ArrayList<AccessibilityNodeInfo> inputs) {
        if(n==null)return;
        if("android.widget.EditText".contentEquals(n.getClassName()==null?"":n.getClassName()))inputs.add(n);
        for(int i=0;i<n.getChildCount();i++)collectInputs(n.getChild(i),inputs);
    }
}
