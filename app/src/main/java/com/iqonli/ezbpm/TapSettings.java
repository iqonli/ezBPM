package com.iqonli.ezbpm;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.HapticFeedbackConstants;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

final class TapSettings {
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tap_feedback",Context.MODE_PRIVATE); }
    static boolean onDown(Context c) { return prefs(c).getBoolean("down",true); }
    static double tolerance(Context c) { return Double.parseDouble(prefs(c).getString("tolerance","20"))/100.0; }
    static LinkedHashMap<String,Integer> effects() {
        TreeMap<String,Integer> available=new TreeMap<>();
        for(Field f:HapticFeedbackConstants.class.getFields()) {
            if(f.getType()!=int.class || !Modifier.isStatic(f.getModifiers()) || f.getName().startsWith("FLAG_") || f.getName().equals("NO_HAPTICS"))continue;
            try { int value=f.getInt(null); if(value>=0)available.put(f.getName(),value); }
            catch(IllegalAccessException ignored) { }
        }
        // CONFIRM was added in API 30; older versions use the existing key feedback.
        available.putIfAbsent("CONFIRM",HapticFeedbackConstants.VIRTUAL_KEY);
        LinkedHashMap<String,Integer> result=new LinkedHashMap<>();result.put("NONE",-1);
        Set<Integer> seen=new HashSet<>();
        for(Map.Entry<String,Integer> e:available.entrySet()) {
            if(e.getKey().equals("CONFIRM") || seen.add(e.getValue()))result.put(e.getKey(),e.getValue());
        }
        return result;
    }
    static String selected(Context c,String key) { return prefs(c).getString(key,key.equals("release")?"NONE":"CONFIRM"); }
    static void feedback(View v,String key) { play(v,selected(v.getContext(),key)); }
    static void play(View v,String name) {
        Integer effect=effects().get(name);
        if(effect!=null && effect>=0)v.performHapticFeedback(effect);
    }
}
