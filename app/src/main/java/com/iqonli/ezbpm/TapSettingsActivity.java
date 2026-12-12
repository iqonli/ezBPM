package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

public final class TapSettingsActivity extends Activity {
    private EditText tolerance;
    private AlertDialog previewDialog;
    private boolean restoring;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);setTitle("判定与振动");
        if(getActionBar()!=null)getActionBar().setDisplayHomeAsUpEnabled(true);
        FocusLayout body=new FocusLayout(this);body.setPadding(dp(16),dp(16),dp(16),dp(16));
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout actions=new LinearLayout(this);actions.setPadding(dp(12),dp(8),dp(12),dp(8));
        Button preview=action("振动预览"),reset=action("恢复默认");
        actions.addView(preview,new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(reset,new LinearLayout.LayoutParams(0,-2,1));
        preview.setOnClickListener(v->{tolerance.clearFocus();showPreview();});
        reset.setOnClickListener(v->{
            restoring=true;tolerance.clearFocus();
            TapSettings.prefs(this).edit().remove("down").remove("tolerance").remove("press").remove("release").remove("loop").apply();
            recreate();
        });
        setContentView(page);
        section(body,"设置Tap Tempo");
        LinearLayout timing=row(body,"判定");
        Button toggle=new Button(this);toggle.setAllCaps(false);toggle.setStateListAnimator(null);toggle.setElevation(0);
        updateToggle(toggle);timing.addView(toggle,new LinearLayout.LayoutParams(0,dp(48),1));
        toggle.setOnClickListener(v->{TapSettings.prefs(this).edit().putBoolean("down",!TapSettings.onDown(this)).apply();updateToggle(toggle);});
        LinearLayout range=row(body,"异常判定容错");
        tolerance=new EditText(this);tolerance.setSingleLine(true);tolerance.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        tolerance.setText(TapSettings.prefs(this).getString("tolerance","20"));
        range.addView(tolerance,new LinearLayout.LayoutParams(0,dp(48),1));
        TextView percent=new TextView(this);percent.setText("%");range.addView(percent);
        tolerance.setOnFocusChangeListener((v,focused)->{if(!focused && !restoring)commitTolerance();});
        choice(body,"按下时振动","press");choice(body,"抬起时振动","release");
        body.addView(new View(this),new LinearLayout.LayoutParams(1,dp(24)));
        section(body,"设置Loop");choice(body,"PLAY卡片振动","loop");
        body.addView(actions,new LinearLayout.LayoutParams(-1,-2));
    }
    private Button action(String text) {
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);
        b.setStateListAnimator(null);b.setElevation(0);b.setTranslationZ(0);
        return b;
    }
    private void showPreview() {
        if(previewDialog!=null)previewDialog.dismiss();
        PreviewFlow flow=new PreviewFlow();flow.setPadding(dp(12),dp(8),dp(12),dp(8));
        for(String name:TapSettings.effects().keySet()) {
            if(name.equals("NONE"))continue;
            Button button=action(name);
            final boolean[] touched={false};
            button.setOnTouchListener((v,event)->{
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN) {
                    touched[0]=true;TapSettings.play(v,name);
                } else if(event.getActionMasked()==MotionEvent.ACTION_CANCEL)touched[0]=false;
                return false;
            });
            button.setOnClickListener(v->{if(!touched[0])TapSettings.play(v,name);touched[0]=false;});
            flow.addView(button,new ViewGroup.LayoutParams(-2,-2));
        }
        ScrollView scroll=new ScrollView(this);scroll.addView(flow);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll).setNegativeButton("返回",null).create();
        previewDialog=dialog;
        dialog.setOnDismissListener(d->{if(previewDialog==dialog)previewDialog=null;});dialog.show();
    }
    private final class PreviewFlow extends ViewGroup {
        PreviewFlow(){super(TapSettingsActivity.this);}
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int width=MeasureSpec.getSize(widthSpec);
            int available=Math.max(0,width-getPaddingLeft()-getPaddingRight());
            int x=0,y=0,lineHeight=0;
            for(int i=0;i<getChildCount();i++) {
                View child=getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(available,MeasureSpec.AT_MOST),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                int w=child.getMeasuredWidth(),h=child.getMeasuredHeight();
                if(x>0 && x+w>available){y+=lineHeight;x=0;lineHeight=0;}
                x+=w;lineHeight=Math.max(lineHeight,h);
            }
            setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(y+lineHeight+getPaddingTop()+getPaddingBottom(),heightSpec));
        }
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
            int available=right-left-getPaddingLeft()-getPaddingRight();
            int x=0,y=getPaddingTop(),lineHeight=0;
            for(int i=0;i<getChildCount();i++) {
                View child=getChildAt(i);int w=child.getMeasuredWidth(),h=child.getMeasuredHeight();
                if(x>0 && x+w>available){y+=lineHeight;x=0;lineHeight=0;}
                child.layout(getPaddingLeft()+x,y,getPaddingLeft()+x+w,y+h);
                x+=w;lineHeight=Math.max(lineHeight,h);
            }
        }
    }
    private void updateToggle(Button b) {
        b.setText(TapSettings.onDown(this)?"按下时":"抬起时");
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,UiIcons.get(this,R.drawable.ic_swap_horiz),null);
        b.setTextColor(0xFF1976D2);
    }
    private void commitTolerance() {
        String raw=tolerance.getText().toString().trim();
        try {
            if(!raw.matches("[0-9]+(?:\\.[0-9]+)?"))throw new NumberFormatException();
            double value=Double.parseDouble(raw);
            if(!Double.isFinite(value)||value<=0||value>100)throw new NumberFormatException();
            TapSettings.prefs(this).edit().putString("tolerance",raw).apply();
        } catch(NumberFormatException invalid) {
            tolerance.setText(TapSettings.prefs(this).getString("tolerance","20"));
            AppMessages.error(this,"异常判定容错必须为大于0且不超过100的数值。");
        }
    }
    private void choice(LinearLayout body,String label,String key) {
        LinearLayout line=row(body,label);
        ArrayList<String> names=new ArrayList<>(TapSettings.effects().keySet());
        String saved=TapSettings.selected(this,key);int index=names.indexOf(saved);if(index<0)index=0;
        Spinner spinner=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);
        spinner.setSelection(index);line.addView(spinner,new LinearLayout.LayoutParams(0,dp(48),1));
        final int[] previous={index};
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent) { }
            public void onItemSelected(AdapterView<?> parent,View v,int position,long id) {
                if(position==previous[0])return;previous[0]=position;
                String name=names.get(position);TapSettings.prefs(TapSettingsActivity.this).edit().putString(key,name).apply();
                TapSettings.play(spinner,name);
            }
        });
    }
    private LinearLayout row(LinearLayout body,String text) {
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(56));
        TextView label=new TextView(this);label.setText(text);label.setTextSize(16);label.setTextColor(0xFF333333);
        row.addView(label,new LinearLayout.LayoutParams(dp(132),-2));body.addView(row,new LinearLayout.LayoutParams(-1,-2));return row;
    }
    private void section(LinearLayout body,String text) {
        TextView label=new TextView(this);label.setText(text);label.setTextSize(16);label.setTextColor(0xFF757575);
        label.setPadding(0,dp(8),0,dp(12));body.addView(label);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public boolean onOptionsItemSelected(android.view.MenuItem item){if(item.getItemId()==android.R.id.home){finish();return true;}return super.onOptionsItemSelected(item);}
    @Override protected void onPause(){if(tolerance!=null && !restoring)tolerance.clearFocus();super.onPause();}
    @Override protected void onDestroy(){if(previewDialog!=null)previewDialog.dismiss();AppMessages.dismiss(this);super.onDestroy();}
}
