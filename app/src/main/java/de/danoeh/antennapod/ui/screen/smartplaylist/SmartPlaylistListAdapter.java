package de.danoeh.antennapod.ui.screen.smartplaylist;

import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import de.danoeh.antennapod.databinding.SmartPlaylistItemBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

abstract class SmartPlaylistListAdapter extends RecyclerView.Adapter<SmartPlaylistListAdapter.Holder> {
    private final List<Row> rows = new ArrayList<>();
    private final ItemTouchHelper itemTouchHelper;
    private final int primaryIcon;
    private final int primaryLabel;
    private final boolean showMoreButton;

    SmartPlaylistListAdapter(@DrawableRes int primaryIcon, @StringRes int primaryLabel, boolean showMoreButton) {
        this.primaryIcon = primaryIcon;
        this.primaryLabel = primaryLabel;
        this.showMoreButton = showMoreButton;
        itemTouchHelper = new ItemTouchHelper(new DragCallback());
    }

    abstract void onItemClick(int position);

    abstract void onPrimaryClick(int position);

    void onMoreClick(View anchor, int position) {
    }

    abstract void onItemMoved(int from, int to);

    void onMoveFinished() {
    }

    void attachTo(RecyclerView recyclerView) {
        recyclerView.setAdapter(this);
        itemTouchHelper.attachToRecyclerView(recyclerView);
    }

    void setRows(List<Row> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        SmartPlaylistItemBinding binding = SmartPlaylistItemBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        binding.primaryButton.setImageResource(primaryIcon);
        binding.primaryButton.setContentDescription(parent.getContext().getString(primaryLabel));
        binding.moreButton.setVisibility(showMoreButton ? View.VISIBLE : View.GONE);
        return new Holder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Row row = rows.get(position);
        holder.binding.titleLabel.setText(row.title);
        holder.binding.descriptionLabel.setText(row.description);
        holder.binding.descriptionLabel.setVisibility(row.description.isEmpty() ? View.GONE : View.VISIBLE);
        holder.binding.warningLabel.setVisibility(row.unavailable ? View.VISIBLE : View.GONE);
        holder.binding.getRoot().setOnClickListener(v -> {
            if (holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                onItemClick(holder.getBindingAdapterPosition());
            }
        });
        holder.binding.primaryButton.setOnClickListener(v -> {
            if (holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                onPrimaryClick(holder.getBindingAdapterPosition());
            }
        });
        holder.binding.moreButton.setOnClickListener(v -> {
            if (holder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                onMoreClick(v, holder.getBindingAdapterPosition());
            }
        });
        holder.binding.dragHandle.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                itemTouchHelper.startDrag(holder);
            }
            return false;
        });
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class Row {
        private final String title;
        private final String description;
        private final boolean unavailable;

        Row(String title, String description, boolean unavailable) {
            this.title = title;
            this.description = description;
            this.unavailable = unavailable;
        }
    }

    static class Holder extends RecyclerView.ViewHolder {
        private final SmartPlaylistItemBinding binding;

        Holder(SmartPlaylistItemBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    private class DragCallback extends ItemTouchHelper.SimpleCallback {
        private boolean moved = false;

        DragCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                              @NonNull RecyclerView.ViewHolder target) {
            int from = viewHolder.getBindingAdapterPosition();
            int to = target.getBindingAdapterPosition();
            if (from < 0 || to < 0 || from >= rows.size() || to >= rows.size()) {
                return false;
            }
            Collections.swap(rows, from, to);
            notifyItemMoved(from, to);
            onItemMoved(from, to);
            moved = true;
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
        }

        @Override
        public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            super.clearView(recyclerView, viewHolder);
            if (moved) {
                moved = false;
                onMoveFinished();
            }
        }
    }
}
