/**
 * Shows a settings form in the client UI toolkit: {@link org.fogofwarlabs.sc4j.engine.app.form.SettingsFormPanel} lays out one row per setting
 * of a {@link org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm}, the headless form model the launcher's pre-run form shares, with the
 * view a {@link org.fogofwarlabs.sc4j.engine.app.form.FieldViewRegistry} gives each setting type or setting. A view binds its widgets in the
 * controller of the layer the form joins and passes every edit to its field; applying the form sets the typed values of the run.
 */
package org.fogofwarlabs.sc4j.engine.app.form;
