/// <reference path="../pb_data/types.d.ts" />

/**
 * Admin lock for an account.
 *
 * `is_active` only pauses the account in the app UI (`/me` returns 403); the
 * admin panel also needs a state that blocks the login itself. `is_locked` is
 * checked by the onRecordAuthRequest hook in pb_hooks/main.pb.js, so a locked
 * account cannot obtain a token at all. Hidden: the client never needs it.
 */
migrate(
    (app) => {
        const collection = app.findCollectionByNameOrId("users");

        if (!collection.fields.getByName("is_locked")) {
            collection.fields.add(
                new BoolField({
                    name: "is_locked",
                    required: false,
                    hidden: true,
                })
            );
        }

        app.save(collection);
    },
    (app) => {
        try {
            const collection = app.findCollectionByNameOrId("users");
            collection.fields.removeByName("is_locked");
            app.save(collection);
        } catch (err) {
            // nothing to revert
        }
    }
);