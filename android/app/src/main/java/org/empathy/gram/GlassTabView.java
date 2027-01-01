// Adapted from Telegram Android 6121048f, GPL-2.0-or-later. See NOTICE.md.
package org.empathy.gram;
import android.graphics.*;
import android.view.*;
import android.content.Context;
import static org.empathy.gram.Pixels.dp;
import android.widget.*;
import android.text.TextPaint;
import android.util.TypedValue;
import com.airbnb.lottie.*;
import com.airbnb.lottie.model.KeyPath;
import com.airbnb.lottie.value.LottieValueCallback;
final class GlassTabView extends FrameLayout implements MainTabsLayout.Tab {
    private static final java.util.concurrent.ConcurrentMap<Integer,LottieComposition> animations=new java.util.concurrent.ConcurrentHashMap<>();
    static void preload(Context context){
        for(int res:new int[]{R.raw.tab_chats,R.raw.tab_contacts,R.raw.tab_calls,R.raw.tab_settings}){
            if(animations.containsKey(res))continue;
            LottieComposition c=LottieCompositionFactory.fromRawResSync(context,res).getValue();
            if(c!=null)animations.put(res,c);
        }
    }
    final TextView textView;
    final LottieAnimationView imageView;
    final TextPaint defaultTextPaint;
    final int normal,accent;
    boolean active;
    GlassTabView(Main a,String name,int raw){
        super(a);normal=a.night?0xffc7d7e5:0xff414954;accent=a.accent;
        textView=a.bold(name,normal,12);textView.setGravity(Gravity.CENTER);a.single(textView);
        defaultTextPaint=new TextPaint(textView.getPaint());
        LayoutParams iconParams=new LayoutParams(dp(24),dp(24),Gravity.CENTER_HORIZONTAL|Gravity.TOP);
        iconParams.topMargin=dp(4);
        if(raw!=0){
            imageView=new LottieAnimationView(a);
            imageView.addLottieOnCompositionLoadedListener(c->updateColor());
            LottieComposition ready=animations.get(raw);
            if(ready!=null)imageView.setComposition(ready);
            else{
                ImageView fallback=a.icon(raw==R.raw.tab_contacts?"user":raw==R.raw.tab_calls?"phone":raw==R.raw.tab_settings?"settings":"reply",name,normal,null);
                a.pad(fallback,1,1);addView(fallback,iconParams);
                imageView.addLottieOnCompositionLoadedListener(c->fallback.setVisibility(GONE));
                imageView.setAnimation(raw);
            }
            imageView.setProgress(0);addView(imageView,iconParams);
        }else{imageView=null;addView(a.avatar(a.me,a.myName,24),iconParams);}
        LayoutParams lp=new LayoutParams(-1,dp(19),Gravity.BOTTOM);lp.bottomMargin=dp(3);addView(textView,lp);
        setContentDescription(name);setFocusable(true);
    }
    void updateColor(){
        if(imageView!=null)imageView.addValueCallback(new KeyPath("**"),LottieProperty.COLOR_FILTER,
            new LottieValueCallback<ColorFilter>(new PorterDuffColorFilter(active?accent:normal,PorterDuff.Mode.SRC_IN)));
    }
    boolean isTabSelected(){return active;}
    void setSelected(boolean value,boolean animate){
        if(value==active)return;
        active=value;super.setSelected(value);textView.setTextColor(value?accent:normal);updateColor();
        if(imageView!=null){
            imageView.setProgress(value?1f:0f);
            if(value&&animate){imageView.setProgress(0);imageView.setSpeed(.45f);imageView.playAnimation();}
        }
    }
    public float measureTextWidth() {
        return defaultTextPaint.measureText(textView.getText().toString());
    }

    private TextPaint scaledTextPaint;

    @Override
    public float measureTextWidth(float textSizeDp) {
        if (scaledTextPaint == null) {
            scaledTextPaint = new TextPaint(defaultTextPaint);
        }
        scaledTextPaint.setTextSize(dp(textSizeDp));
        return scaledTextPaint.measureText(textView.getText().toString());
    }

    @Override
    public void setTextSizeDp(float textSizeDp) {
        final float px = dp(textSizeDp);
        if (textView.getTextSize() != px) {
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textSizeDp);
            defaultTextPaint.setTextSize(px);
        }
    }

}
