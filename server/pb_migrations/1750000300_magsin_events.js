/// <reference path="../pb_data/types.d.ts" />

/**
 * magsin_events
 *
 * One row per (user, type) holding the latest support signal: when the account
 * last loaded its configs and when a tunnel last came up, plus the app version
 * and device model. It carries no address, link or credential.
 *
 * No client rules are set on purpose: only server-side code (pb_hooks) may read
 * or write these rows, so neither the app nor a stolen user token can inspect
 * other accounts.
 */
migrate(
    (app) => {
        const collection = new Collection({
            type: "base",
            name: "magsin_events",
        });

        collection.listRule = null;
        collection.viewRule = null;
        collection.createRule = null;
        collection.updateRule = null;
        collection.deleteRule = null;

        collection.fields.add(
            new TextField({ name: "key", required: true, max: 128 })
        );
        collection.fields.add(
            new TextField({ name: "user", required: true, max: 64 })
        );
        collection.fields.add(
            new TextField({ name: "username", required: false, max: 64 })
        );
        collection.fields.add(
            new TextField({ name: "type", required: true, max: 32 })
        );
        collection.fields.add(
            new TextField({ name: "app_version", required: false, max: 40 })
        );
        collection.fields.add(
            new TextField({ name: "device", required: false, max: 60 })
        );
        collection.fields.add(
            new TextField({ name: "detail", required: false, max: 80 })
        );
        collection.fields.add(
            new TextField({ name: "last_at", required: false, max: 40 })
        );
        collection.fields.add(new NumberField({ name: "count" }));

        // One row per user+type: upsert keeps the collection tiny.
        collection.addIndex("idx_magsin_events_key", true, "key", "");
        collection.addIndex("idx_magsin_events_user", false, "user", "");

        app.save(collection);
    },
    (app) => {
        try {
            app.delete(app.findCollectionByNameOrId("magsin_events"));
        } catch (err) {
            // nothing to revert
        }
    }
);
