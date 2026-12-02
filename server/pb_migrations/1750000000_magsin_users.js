/// <reference path="../pb_data/types.d.ts" />

/**
 * users (auth collection)
 *
 * PocketBase seeds a default email-based `users` collection on a fresh install.
 * This migration reconfigures that collection in place (no data loss) instead
 * of creating a second one:
 *
 *   - login identity becomes `username`; email stays optional and unused
 *   - `pg_sub_url` is marked `hidden`, so even the record owner cannot read it
 *     back through the API. Only server-side code (pb_hooks) can read it.
 *   - no public sign-up: create/update/delete are superuser-only
 *   - view is limited to the caller's own record
 */
migrate(
    (app) => {
        let collection;
        try {
            collection = app.findCollectionByNameOrId("users");
        } catch (err) {
            collection = new Collection({ type: "auth", name: "users" });
        }

        // --- rules -------------------------------------------------------
        collection.authRule = "";
        collection.manageRule = null;
        collection.listRule = null;
        collection.createRule = null;
        collection.updateRule = null;
        collection.deleteRule = null;
        collection.viewRule = "id = @request.auth.id";

        // --- username is the login identity ------------------------------
        collection.passwordAuth = {
            enabled: true,
            identityFields: ["username"],
        };

        // --- custom fields (added only if missing) -----------------------
        if (!collection.fields.getByName("username")) {
            collection.fields.add(
                new TextField({
                    name: "username",
                    required: true,
                    min: 3,
                    max: 64,
                    pattern: "^[a-zA-Z0-9_.@-]+$",
                })
            );
        }

        if (!collection.fields.getByName("pg_sub_url")) {
            collection.fields.add(
                new TextField({
                    name: "pg_sub_url",
                    required: false,
                    hidden: true,
                    max: 1000,
                })
            );
        }

        if (!collection.fields.getByName("is_active")) {
            collection.fields.add(new BoolField({ name: "is_active" }));
        }

        if (!collection.fields.getByName("plan_note")) {
            collection.fields.add(
                new TextField({ name: "plan_note", required: false, max: 200 })
            );
        }

        // Email is not used by this app; keep it optional so an admin can
        // create users with only a username and password.
        const emailField = collection.fields.getByName("email");
        if (emailField) {
            emailField.required = false;
        }

        // --- username must be unique for password auth -------------------
        collection.addIndex("idx_users_username", true, "username", "");

        app.save(collection);
    },
    (app) => {
        // Restore the default shape just enough to stay reversible.
        try {
            const collection = app.findCollectionByNameOrId("users");
            collection.removeIndex("idx_users_username");
            collection.passwordAuth = { enabled: true, identityFields: ["email"] };
            app.save(collection);
        } catch (err) {
            // nothing to revert
        }
    }
);
