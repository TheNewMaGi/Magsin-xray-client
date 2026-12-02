/// <reference path="../pb_data/types.d.ts" />

/**
 * The admin panel can generate short usernames (default 6, down to 1
 * character), and the app does not care about the length: it posts whatever
 * the customer types. The collection was created with `min: 3`, which rejected
 * those names at save time, so lower it to 1.
 *
 * The pattern stays permissive on purpose: records created before this change
 * may contain underscores or dots, and a stricter pattern would make them
 * unsaveable. The admin API enforces alphanumeric-only for new users.
 */
migrate(
    (app) => {
        const collection = app.findCollectionByNameOrId("users");
        const field = collection.fields.getByName("username");
        if (!field) return;
        field.min = 1;
        app.save(collection);
    },
    (app) => {
        const collection = app.findCollectionByNameOrId("users");
        const field = collection.fields.getByName("username");
        if (!field) return;
        field.min = 3;
        app.save(collection);
    }
);
