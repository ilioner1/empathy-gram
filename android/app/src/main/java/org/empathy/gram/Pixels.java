package org.empathy.gram;
import android.content.res.Resources;
import android.graphics.Color;
final class Pixels{
    static final float density=Resources.getSystem().getDisplayMetrics().density;
    static int dp(float x){return Math.round(density*x);}
    static float dpf2(float x){return density*x;}
    static float lerp(float a,float b,float t){return a+(b-a)*t;}
    static int mix(int a,int b,float t,float alpha){
        return Color.argb((int)(alpha*255),(int)lerp(Color.red(a),Color.red(b),t),(int)lerp(Color.green(a),Color.green(b),t),(int)lerp(Color.blue(a),Color.blue(b),t));
    }
}
