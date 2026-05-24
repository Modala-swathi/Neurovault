package com.example.stegovaultmp.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.stegovaultmp.R;
import com.example.stegovaultmp.database.SecretContact;
import com.example.stegovaultmp.utils.AuditLogger;
import java.util.ArrayList;
import java.util.List;

public class SecretContactAdapter extends RecyclerView.Adapter<SecretContactAdapter.ViewHolder> {

    public interface OnContactListener {
        void onContactClick(SecretContact contact);
        void onContactLongClick(SecretContact contact);
    }

    private final List<SecretContact> contacts = new ArrayList<>();
    private OnContactListener listener;

    public void setOnContactListener(OnContactListener listener) {
        this.listener = listener;
    }

    public void updateContacts(List<SecretContact> list) {
        contacts.clear();
        if (list != null) {
            contacts.addAll(list);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_secret_contact, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SecretContact contact = contacts.get(position);
        holder.bind(contact);
    }

    @Override
    public int getItemCount() {
        return contacts.size();
    }

    class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvContactName;
        private final TextView tvContactMeta;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvContactName = itemView.findViewById(R.id.tvContactName);
            tvContactMeta = itemView.findViewById(R.id.tvContactMeta);
        }

        void bind(SecretContact contact) {
            String name = contact.displayName != null ? contact.displayName : "Secret contact";
            String meta = contact.displayMeta != null ? contact.displayMeta : "Tap to view details\nLong press to delete";
            tvContactName.setText(name);
            tvContactMeta.setText(meta);

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onContactClick(contact);
            });
            itemView.setOnLongClickListener(v -> {
                if (listener != null) listener.onContactLongClick(contact);
                return true;
            });
        }
    }
}
