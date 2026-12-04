package com.example.shuttlebus.lostitem;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.core.view.WindowCompat;

import com.example.shuttlebus.R;

public class LostItemDialog extends DialogFragment {

    private static final String ARG_ITEM_ID = "arg_lost_item_id";

    // (변경) 사진이 커서 분실물 전체를 넘기지 않고 id만 넘긴 뒤 LostItemRepository 캐시에서 찾는다
    public static LostItemDialog newInstance(LostItem item) {
        LostItemDialog fragment = new LostItemDialog();
        Bundle args = new Bundle();
        args.putString(ARG_ITEM_ID, item.getId());
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NO_FRAME, 0);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) {
            Window window = dialog.getWindow();
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowCompat.setDecorFitsSystemWindows(window, true);

            WindowManager.LayoutParams params = window.getAttributes();
            params.windowAnimations = 0;
            window.setAttributes(params);
        }
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.lost_item_dialog, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        String itemId = getArguments() != null ? getArguments().getString(ARG_ITEM_ID) : null;
        LostItem item = itemId != null ? LostItemRepository.get(itemId) : null;
        if (item == null) {
            dismiss();
            return;
        }

        ImageView dialog_photo = view.findViewById(R.id.dialog_photo);
        TextView dialog_bus = view.findViewById(R.id.dialog_bus);
        TextView dialog_date = view.findViewById(R.id.dialog_date);
        TextView dialog_location = view.findViewById(R.id.dialog_location);
        TextView dialog_description = view.findViewById(R.id.dialog_description);
        TextView dialog_postedDate = view.findViewById(R.id.dialog_postedDate);

        android.graphics.Bitmap photo = PhotoCodec.decode(item.getId(), item.getPhoto());
        if (photo != null) {
            dialog_photo.setImageBitmap(photo);
        }

        dialog_bus.setText(item.getShuttleBus());
        dialog_date.setText(item.getDateTime());
        dialog_location.setText(item.getLocation());
        dialog_description.setText(item.getDescription());
        dialog_postedDate.setText(item.getPostedDate() + " · " + item.getStatus());

        View lost_item_dialog = view.findViewById(R.id.lost_item_dialog);
        lost_item_dialog.setOnClickListener(v -> dismiss());
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }
}
