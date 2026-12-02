/// <reference path="../pb_data/types.d.ts" />

/**
 * Extra bookkeeping fields for users created from the web admin panel.
 *
 * They are hidden from the app: `/api/magsin/me` still reads live state from
 * PasarGuard, these only let the admin list work without a panel round-trip
 * per row (and survive a panel outage).
 */
migrate(
    (app) => {
        const collection = app.findCollectionByNameOrId("users");

        if (!collection.fields.getByName("data_limit_bytes")) {
            collection.fields.add(
                new NumberField({
                    name: "data_limit_bytes",
                    required: false,
                    hidden: true,
                })
            );
        }

        if (!collection.fields.getByName("expire_at")) {
            collection.fields.add(
                new DateField({
                    name: "expire_at",
                    required: false,
                    hidden: true,
                })
            );
        }

        if (!collection.fields.getByName("pg_username")) {
            collection.fields.add(
                new TextField({
                    name: "pg_username",
                    required: false,
                    hidden: true,
                    max: 64,
                })
            );
        }

        if (!collection.fields.getByName("provision_source")) {
            collection.fields.add(
                new TextField({
                    name: "provision_source",
                    required: false,
                    hidden: true,
                    max: 40,
                })
            );
        }

        app.save(collection);
    },
    (app) => {
        try {
            const collection = app.findCollectionByNameOrId("users");
            collection.fields.removeByName("data_limit_bytes");
            collection.fields.removeByName("expire_at");
            collection.fields.removeByName("pg_username");
            collection.fields.removeByName("provision_source");
            app.save(collection);
        } catch (err) {
            // nothing to revert
        }
    }
);
