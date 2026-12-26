package org.reilennux.swipefotos;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

final class SwipeCardView extends FrameLayout {

    interface Listener {
        void onSwiped(int direction);
    }

    static final int LEFT = -1;
    static final int RIGHT = 1;

    private static final int COLOR_KEEP = Color.rgb(46, 158, 91);
    private static final int COLOR_DELETE = Color.rgb(220, 58, 66);

    private final ImageView imageView;
    private final ProgressBar progressBar;
    private final TextView messageView;
    private final TextView keepLabel;
    private final TextView deleteLabel;
    private final float density;
    private final int touchSlop;

    private VelocityTracker velocityTracker;
    private ValueAnimator animator;
    private Listener listener;
    private float startX;
    private float startY;
    private float baseX;
    private float baseY;
    private boolean dragging;
    private boolean swipeEnabled;

    SwipeCardView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        setBackground(rounded(Color.rgb(22, 22, 24), dp(24)));
        setClipToOutline(true);
        setOutlineProvider(ViewOutlineProvider.BACKGROUND);

        imageView = new ImageView(context);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(imageView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        progressBar = new ProgressBar(context);
        addView(progressBar, new LayoutParams(dp(42), dp(42), Gravity.CENTER));

        messageView = new TextView(context);
        messageView.setTextColor(Color.rgb(190, 190, 195));
        messageView.setTextSize(16);
        messageView.setGravity(Gravity.CENTER);
        messageView.setPadding(dp(24), dp(24), dp(24), dp(24));
        messageView.setVisibility(GONE);
        addView(messageView, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        keepLabel = makeLabel("CONSERVAR", COLOR_KEEP);
        LayoutParams keepLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        keepLp.setMargins(dp(18), dp(18), 0, 0);
        addView(keepLabel, keepLp);

        deleteLabel = makeLabel("ELIMINAR", COLOR_DELETE);
        LayoutParams deleteLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        deleteLp.setMargins(0, dp(18), dp(18), 0);
        addView(deleteLabel, deleteLp);

        hideLabels();
    }

    void setSwipeListener(Listener listener) {
        this.listener = listener;
    }

    void showLoading() {
        cancelAnimator();
        swipeEnabled = false;
        resetCard();
        hideLabels();
        imageView.setImageDrawable(null);
        messageView.setVisibility(GONE);
        progressBar.setVisibility(VISIBLE);
    }

    void showBitmap(Bitmap bitmap) {
        progressBar.setVisibility(GONE);
        messageView.setVisibility(GONE);
        imageView.setImageBitmap(bitmap);
        swipeEnabled = true;
    }

    void showError() {
        progressBar.setVisibility(GONE);
        imageView.setImageDrawable(null);
        messageView.setText("No se pudo mostrar esta imagen\nDesliza → para conservarla");
        messageView.setVisibility(VISIBLE);
        swipeEnabled = true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!swipeEnabled) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelAnimator();
                startX = event.getRawX();
                startY = event.getRawY();
                baseX = getTranslationX();
                baseY = getTranslationY();
                dragging = false;
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(event);
                return true;

            case MotionEvent.ACTION_MOVE: {
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                }
                float dx = event.getRawX() - startX;
                float dy = event.getRawY() - startY;
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                }
                if (dragging) {
                    float tx = baseX + dx;
                    setTranslationX(tx);
                    setTranslationY(baseY + dy * 0.15f);
                    setRotation((tx / Math.max(1f, getWidth())) * 14f);
                    updateLabels(tx);
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float dx = getTranslationX();
                float vx = 0f;
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                    vx = velocityTracker.getXVelocity();
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                boolean cancelled = event.getActionMasked() == MotionEvent.ACTION_CANCEL;
                float threshold = Math.max(dp(82), getWidth() * 0.25f);
                int direction = 0;
                if (!cancelled && (dx > threshold || (dx > dp(24) && vx > 1100f))) {
                    direction = RIGHT;
                } else if (!cancelled && (dx < -threshold || (dx < -dp(24) && vx < -1100f))) {
                    direction = LEFT;
                }
                dragging = false;
                if (direction != 0) {
                    completeSwipe(direction);
                } else if (dx != 0f || getTranslationY() != 0f || getRotation() != 0f) {
                    springBack();
                } else {
                    hideLabels();
                }
                return true;
            }

            default:
                return true;
        }
    }

    private void completeSwipe(int direction) {
        swipeEnabled = false;
        float fromX = getTranslationX();
        float fromY = getTranslationY();
        float fromRot = getRotation();
        float targetX = direction * (getWidth() + dp(160) + Math.abs(fromX));
        float targetRot = direction * 18f;
        final Listener currentListener = listener;
        animateCard(fromX, fromY, fromRot, targetX, fromY, targetRot, 200, () -> {
            resetCard();
            hideLabels();
            if (currentListener != null) {
                currentListener.onSwiped(direction);
            }
        });
    }

    private void springBack() {
        animateCard(getTranslationX(), getTranslationY(), getRotation(), 0f, 0f, 0f, 180, () -> {
            resetCard();
            hideLabels();
        });
    }

    private void animateCard(float fromX, float fromY, float fromRot, float toX, float toY, float toRot,
                             long duration, Runnable endAction) {
        cancelAnimator();
        ValueAnimator valueAnimator = ValueAnimator.ofFloat(0f, 1f);
        valueAnimator.setDuration(duration);
        valueAnimator.setInterpolator(new DecelerateInterpolator());
        valueAnimator.addUpdateListener(animation -> {
            float fraction = (float) animation.getAnimatedValue();
            setTranslationX(fromX + (toX - fromX) * fraction);
            setTranslationY(fromY + (toY - fromY) * fraction);
            setRotation(fromRot + (toRot - fromRot) * fraction);
            updateLabels(getTranslationX());
        });
        valueAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (animator == animation) {
                    animator = null;
                }
                if (!cancelled && endAction != null) {
                    endAction.run();
                }
            }
        });
        animator = valueAnimator;
        valueAnimator.start();
    }

    private void cancelAnimator() {
        if (animator != null) {
            ValueAnimator current = animator;
            animator = null;
            current.cancel();
        }
    }

    private void resetCard() {
        setTranslationX(0f);
        setTranslationY(0f);
        setRotation(0f);
    }

    private void updateLabels(float dx) {
        float threshold = Math.max(dp(82), getWidth() * 0.25f);
        if (dx > 0f) {
            deleteLabel.setAlpha(0f);
            keepLabel.setAlpha(Math.min(1f, dx / threshold));
        } else if (dx < 0f) {
            keepLabel.setAlpha(0f);
            deleteLabel.setAlpha(Math.min(1f, -dx / threshold));
        } else {
            hideLabels();
        }
    }

    private void hideLabels() {
        keepLabel.setAlpha(0f);
        deleteLabel.setAlpha(0f);
    }

    private TextView makeLabel(String text, int color) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextColor(Color.WHITE);
        label.setTextSize(16);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setLetterSpacing(0.08f);
        label.setPadding(dp(14), dp(8), dp(14), dp(8));
        label.setBackground(rounded(color, dp(10)));
        return label;
    }

    private GradientDrawable rounded(int color, int radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
