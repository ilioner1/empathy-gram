// Adapted for Empathy Gram from Telegram Android 13.5.0 (6121048f).
// Copyright Telegram Android contributors. GPL-2.0-or-later. See NOTICE.md.
package org.empathy.gram;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import android.util.TypedValue;
import android.view.inputmethod.EditorInfo;
import static org.empathy.gram.Pixels.dp;

final class FragmentSearchField extends FrameLayout {
    final EditText editText;
    FragmentSearchField(Main a,String hint){
        super(a);
        setBackground(a.shape(a.night?0xff22303e:0xfff3f4f6,20));
        editText=a.input("");
        editText.setContentDescription(hint);
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        editText.setInputType(editText.getInputType() | InputType.TYPE_TEXT_VARIATION_FILTER);
        editText.setSingleLine(true);
        editText.setBackground(null);
        editText.setVerticalScrollBarEnabled(false);
        editText.setHorizontalScrollBarEnabled(false);
        editText.setPadding(dp(48), 0, dp(48), 0);
        editText.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        editText.setGravity((!Lang.en ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        addView(editText,LayoutHelper.createFrame(-1,-1,Gravity.FILL));
        TextView placeholder=a.text(hint,a.soft,15);
        placeholder.setGravity((Lang.en?Gravity.LEFT:Gravity.RIGHT)|Gravity.CENTER_VERTICAL);
        placeholder.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        a.single(placeholder);
        addView(placeholder,LayoutHelper.createFrame(-1,-1,Gravity.FILL,48,0,48,0));
        ImageView searchIcon=a.icon("lookup",hint,a.soft,null);
        a.pad(searchIcon,1,1);
        addView(searchIcon,LayoutHelper.createFrame(24,24,Gravity.CENTER_VERTICAL|(!Lang.en?Gravity.RIGHT:Gravity.LEFT),12,0,12,0));
        ImageView closeIcon=a.icon("close",Lang.t(3),a.soft,()->editText.setText(""));
        a.pad(closeIcon,11,11);
        addView(closeIcon,LayoutHelper.createFrame(40,40,Gravity.CENTER_VERTICAL|Gravity.END));
        closeIcon.setVisibility(GONE);
        a.watch(editText,s->{
            closeIcon.setVisibility(s.isEmpty()?GONE:VISIBLE);
            placeholder.setVisibility(s.isEmpty()?VISIBLE:GONE);
        });
    }
}
