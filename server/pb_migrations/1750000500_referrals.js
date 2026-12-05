/// <reference path="../pb_data/types.d.ts" />

/**
 * Referral program.
 *
 * Every user gets one personal code (`ref_code`). A brand-new account can
 * redeem somebody else's code once (`ref_redeemed` / `ref_by`); the server
 * then adds the configured bonus GB to both PasarGuard users and writes a row
 * into `referrals` for the audit trail.
 *
 * `referrals` is server-only (null rules): the panel reads it through
 * /api/magsin/admin/referrals, the app never touches the collection.
 */
migrate(
    (app) => {
        const users = app.findCollectionByNameOrId("users");
        if (!users.fields.getByName("ref_code")) {
            users.fields.add(new TextField({ name: "ref_code", required: false, max: 16 }));
        }
        if (!users.fields.getByName("ref_by")) {
            users.fields.add(new TextField({ name: "ref_by", required: false, max: 64 }));
        }
        if (!users.fields.getByName("ref_redeemed")) {
            users.fields.add(new BoolField({ name: "ref_redeemed" }));
        }
        if (!users.fields.getByName("ref_bonus_gb")) {
            users.fields.add(new NumberField({ name: "ref_bonus_gb" }));
        }
        // Partial index: most accounts have no code until they open the invite
        // screen, and SQLite allows only one empty string in a plain UNIQUE.
        users.addIndex("idx_users_ref_code", true, "ref_code", "ref_code != ''");
        users.addIndex("idx_users_ref_redeemed", false, "ref_redeemed", "");
        app.save(users);

        const referrals = new Collection({ type: "base", name: "referrals" });
        referrals.listRule = null;
        referrals.viewRule = null;
        referrals.createRule = null;
        referrals.updateRule = null;
        referrals.deleteRule = null;
        referrals.fields.add(new TextField({ name: "code", required: true, max: 16 }));
        referrals.fields.add(new TextField({ name: "inviter", required: true, max: 64 }));
        referrals.fields.add(new TextField({ name: "inviter_username", required: false, max: 64 }));
        referrals.fields.add(new TextField({ name: "invitee", required: true, max: 64 }));
        referrals.fields.add(new TextField({ name: "invitee_username", required: false, max: 64 }));
        referrals.fields.add(new NumberField({ name: "gb" }));
        referrals.fields.add(new TextField({ name: "status", required: false, max: 20 }));
        referrals.fields.add(new TextField({ name: "created", required: false, max: 40 }));
        referrals.addIndex("idx_referrals_inviter", false, "inviter", "");
        referrals.addIndex("idx_referrals_invitee", true, "invitee", "");
        referrals.addIndex("idx_referrals_created", false, "created", "");
        app.save(referrals);
    },
    (app) => {
        try {
            app.delete(app.findCollectionByNameOrId("referrals"));
        } catch (err) {
            // already gone
        }

        try {
            const users = app.findCollectionByNameOrId("users");
            users.removeIndex("idx_users_ref_code");
            users.removeIndex("idx_users_ref_redeemed");
            ["ref_bonus_gb", "ref_redeemed", "ref_by", "ref_code"].forEach((name) => {
                if (users.fields.getByName(name)) users.fields.removeByName(name);
            });
            app.save(users);
        } catch (err) {
            // nothing to revert
        }
    }
);
