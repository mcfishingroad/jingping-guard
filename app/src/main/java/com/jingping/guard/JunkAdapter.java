package com.jingping.guard;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** List adapter for the cleanup screen. */
final class JunkAdapter extends BaseAdapter {
    interface Listener {
        void onSelectionChanged();

        void onIgnoreRequested(JunkApp app);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final PackageManager packageManager;
    private final List<JunkApp> items = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private final Set<String> recommended = new HashSet<>();
    private final Map<String, Drawable> iconCache = new HashMap<>();
    private final Listener listener;

    JunkAdapter(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.inflater = LayoutInflater.from(context);
        this.packageManager = context.getPackageManager();
        this.listener = listener;
    }

    void setItems(List<JunkApp> apps) {
        items.clear();
        recommended.clear();
        selected.clear();
        if (apps != null) items.addAll(apps);
        for (JunkApp app : items) {
            if (app.isHigh()) {
                recommended.add(app.packageName);
                selected.add(app.packageName);
            }
        }
        notifyDataSetChanged();
    }

    List<JunkApp> getItems() {
        return items;
    }

    List<String> getSelectedPackages() {
        List<String> out = new ArrayList<>();
        for (JunkApp app : items) {
            if (selected.contains(app.packageName)) out.add(app.packageName);
        }
        return out;
    }

    int getSelectedCount() {
        return selected.size();
    }

    int getRecommendedCount() {
        return recommended.size();
    }

    boolean hasSelection() {
        return !selected.isEmpty();
    }

    boolean isAllRecommendedSelected() {
        return !recommended.isEmpty() && selected.containsAll(recommended)
                && selected.size() == recommended.size();
    }

    void selectOnlyRecommended() {
        selected.clear();
        selected.addAll(recommended);
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    void clearSelection() {
        selected.clear();
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    void removePackage(String packageName) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).packageName.equals(packageName)) {
                items.remove(i);
            }
        }
        selected.remove(packageName);
        recommended.remove(packageName);
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public JunkApp getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.row_junk, parent, false);
            holder = new ViewHolder();
            holder.root = (LinearLayout) convertView.findViewById(R.id.junkRow);
            holder.checkBox = (CheckBox) convertView.findViewById(R.id.cbJunk);
            holder.icon = (ImageView) convertView.findViewById(R.id.ivJunkIcon);
            holder.name = (TextView) convertView.findViewById(R.id.tvJunkName);
            holder.pkg = (TextView) convertView.findViewById(R.id.tvJunkPackage);
            holder.risk = (TextView) convertView.findViewById(R.id.tvJunkRisk);
            holder.reasons = (TextView) convertView.findViewById(R.id.tvJunkReasons);
            holder.ignore = (Button) convertView.findViewById(R.id.btnIgnore);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        final JunkApp app = getItem(position);
        holder.name.setText(app.label);
        holder.pkg.setText(app.packageName);
        holder.reasons.setText(app.reasons);

        if (app.isHigh()) {
            holder.risk.setText("高风险");
            holder.risk.setBackgroundResource(R.drawable.bg_badge_danger);
            holder.risk.setTextColor(context.getColor(R.color.danger));
        } else {
            holder.risk.setText("需留意");
            holder.risk.setBackgroundResource(R.drawable.bg_badge_warn);
            holder.risk.setTextColor(context.getColor(R.color.amber_dark));
        }

        Drawable icon = iconCache.get(app.packageName);
        if (icon == null) {
            try {
                icon = packageManager.getApplicationIcon(app.packageName);
            } catch (Exception e) {
                icon = packageManager.getDefaultActivityIcon();
            }
            iconCache.put(app.packageName, icon);
        }
        holder.icon.setImageDrawable(icon);

        final boolean isSelected = selected.contains(app.packageName);
        updateRowBackground(holder.root, isSelected);

        holder.checkBox.setOnCheckedChangeListener(null);
        holder.checkBox.setChecked(isSelected);
        holder.checkBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (isChecked) selected.add(app.packageName);
                else selected.remove(app.packageName);
                updateRowBackground(holder.root, isChecked);
                holder.checkBox.setContentDescription((isChecked ? "取消选择 " : "选择 ") + app.label);
                if (listener != null) listener.onSelectionChanged();
            }
        });

        holder.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                holder.checkBox.toggle();
            }
        });

        holder.ignore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onIgnoreRequested(app);
            }
        });

        holder.checkBox.setContentDescription((isSelected ? "取消选择 " : "选择 ") + app.label);
        return convertView;
    }

    private void updateRowBackground(View row, boolean isSelected) {
        row.setBackgroundResource(isSelected ? R.drawable.bg_card_selected : R.drawable.bg_card);
    }

    private static final class ViewHolder {
        LinearLayout root;
        CheckBox checkBox;
        ImageView icon;
        TextView name;
        TextView pkg;
        TextView risk;
        TextView reasons;
        Button ignore;
    }
}
