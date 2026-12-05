/// <reference path="../pb_data/types.d.ts" />

/**
 * Panel operations: sessions + 2FA, audit trail, payments, plan presets and a
 * cached reconciliation state on each user.
 *
 * Every collection here is server-only (null rules): the panel reaches them
 * through /api/magsin/admin/*, never through the PocketBase REST API.
 */
migrate(
    (app) => {
        const base = (name) => {
            const collection = new Collection({ type: "base", name: name });
            collection.listRule = null;
            collection.viewRule = null;
            collection.createRule = null;
            collection.updateRule = null;
            collection.deleteRule = null;
            return collection;
        };

        // --- admin sessions -------------------------------------------------
        const sessions = base("admin_sessions");
        sessions.fields.add(new TextField({ name: "token_hash", required: true, max: 100 }));
        sessions.fields.add(new TextField({ name: "admin_id", required: true, max: 64 }));
        sessions.fields.add(new TextField({ name: "email", required: false, max: 200 }));
        sessions.fields.add(new TextField({ name: "ip", required: false, max: 64 }));
        sessions.fields.add(new TextField({ name: "user_agent", required: false, max: 200 }));
        sessions.fields.add(new TextField({ name: "created", required: false, max: 40 }));
        sessions.fields.add(new TextField({ name: "last_seen", required: false, max: 40 }));
        sessions.fields.add(new NumberField({ name: "expires_at" }));
        sessions.addIndex("idx_admin_sessions_hash", true, "token_hash", "");
        sessions.addIndex("idx_admin_sessions_admin", false, "admin_id", "");
        app.save(sessions);

        // --- per-admin security settings ------------------------------------
        const settings = base("admin_settings");
        settings.fields.add(new TextField({ name: "admin_id", required: true, max: 64 }));
        settings.fields.add(new TextField({ name: "totp_secret", required: false, max: 64 }));
        settings.fields.add(new BoolField({ name: "totp_enabled" }));
        settings.fields.add(new NumberField({ name: "failures" }));
        settings.fields.add(new NumberField({ name: "window_start" }));
        settings.fields.add(new NumberField({ name: "locked_until" }));
        settings.fields.add(new BoolField({ name: "auto_lock_expired" }));
        settings.addIndex("idx_admin_settings_admin", true, "admin_id", "");
        app.save(settings);

        // --- audit trail ----------------------------------------------------
        const audit = base("admin_audit");
        audit.fields.add(new TextField({ name: "admin_id", required: false, max: 64 }));
        audit.fields.add(new TextField({ name: "admin_email", required: false, max: 200 }));
        audit.fields.add(new TextField({ name: "action", required: true, max: 40 }));
        audit.fields.add(new TextField({ name: "target", required: false, max: 40 }));
        audit.fields.add(new TextField({ name: "target_id", required: false, max: 64 }));
        audit.fields.add(new TextField({ name: "detail", required: false, max: 1000 }));
        audit.fields.add(new TextField({ name: "ip", required: false, max: 64 }));
        audit.fields.add(new TextField({ name: "created", required: false, max: 40 }));
        audit.addIndex("idx_admin_audit_created", false, "created", "");
        audit.addIndex("idx_admin_audit_target", false, "target_id", "");
        app.save(audit);

        // --- payments -------------------------------------------------------
        const payments = base("payments");
        payments.fields.add(new TextField({ name: "user", required: true, max: 64 }));
        payments.fields.add(new TextField({ name: "username", required: false, max: 64 }));
        payments.fields.add(new NumberField({ name: "amount" }));
        payments.fields.add(new TextField({ name: "currency", required: false, max: 8 }));
        payments.fields.add(new TextField({ name: "method", required: false, max: 40 }));
        payments.fields.add(new TextField({ name: "note", required: false, max: 200 }));
        payments.fields.add(new TextField({ name: "paid_at", required: false, max: 40 }));
        payments.fields.add(new NumberField({ name: "period_days" }));
        payments.addIndex("idx_payments_user", false, "user", "");
        payments.addIndex("idx_payments_paid_at", false, "paid_at", "");
        app.save(payments);

        // --- plan presets ---------------------------------------------------
        const presets = base("plan_presets");
        presets.fields.add(new TextField({ name: "name", required: true, max: 60 }));
        presets.fields.add(new NumberField({ name: "gb" }));
        presets.fields.add(new NumberField({ name: "days" }));
        presets.fields.add(new NumberField({ name: "sort" }));
        app.save(presets);

        const seed = [
            { name: "30 GB · 30 روز", gb: 30, days: 30, sort: 10 },
            { name: "50 GB · 60 روز", gb: 50, days: 60, sort: 20 },
            { name: "100 GB · 90 روز", gb: 100, days: 90, sort: 30 },
        ];
        for (let i = 0; i < seed.length; i++) {
            const record = new Record(presets);
            record.set("name", seed[i].name);
            record.set("gb", seed[i].gb);
            record.set("days", seed[i].days);
            record.set("sort", seed[i].sort);
            app.save(record);
        }

        // --- new fields on existing collections -----------------------------
        const users = app.findCollectionByNameOrId("users");
        users.fields.add(new TextField({ name: "panel_state", required: false, max: 20 }));
        users.fields.add(new TextField({ name: "panel_checked_at", required: false, max: 40 }));
        app.save(users);

        const events = app.findCollectionByNameOrId("magsin_events");
        events.fields.add(new TextField({ name: "text", required: false, max: 500 }));
        app.save(events);
    },
    (app) => {
        const remove = (name) => {
            try {
                app.delete(app.findCollectionByNameOrId(name));
            } catch (err) {
                // already gone
            }
        };
        remove("plan_presets");
        remove("payments");
        remove("admin_audit");
        remove("admin_settings");
        remove("admin_sessions");
    }
);
