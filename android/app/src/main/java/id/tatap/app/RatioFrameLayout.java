package id.tatap.app;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** FrameLayout setinggi lebar x 4/3 (poster 3:4) bila tinggi tidak ditetapkan. Dipakai kartu HP. */
public class RatioFrameLayout extends FrameLayout {
    private boolean fixedHeight = false;

    public RatioFrameLayout(Context c) { super(c); }
    public RatioFrameLayout(Context c, AttributeSet a) { super(c, a); }
    public RatioFrameLayout(Context c, AttributeSet a, int s) { super(c, a, s); }

    /** Tinggi tetap (baris beranda): pakai LayoutParams.height apa adanya. */
    public void setFixedHeight(boolean fixed) {
        if (fixedHeight == fixed) return;
        fixedHeight = fixed;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (fixedHeight) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = w * 4 / 3;
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }
}
