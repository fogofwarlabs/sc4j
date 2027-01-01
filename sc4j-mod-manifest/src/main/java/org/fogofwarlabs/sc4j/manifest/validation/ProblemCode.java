package org.fogofwarlabs.sc4j.manifest.validation;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Names the kinds of problems that reading a mod jar, its manifest, its settings schema, a settings value file or setting command line
 * arguments can find. Each kind has a stable code and a short localized message that forms show ({@link #getMessage()}); the generic text of a
 * problem ({@link ValidationProblem#getText()}) is not stable.
 */
public enum ProblemCode {
    /**
     * The mod jar cannot be opened as a zip file.
     */
    ARCHIVE_UNREADABLE("archive.unreadable", texts("The jar is not a valid zip file.", "jar를 zip 파일로 열 수 없음.", "jar 不是有效的 zip 文件。")),
    /**
     * The mod jar holds a class in a package of Java or the engine.
     */
    ARCHIVE_ENTRY("archive.entry", texts("The jar holds a class of Java or the engine.", "jar에 Java 또는 엔진 패키지의 클래스가 있음.",
                                         "jar 中包含 Java 或引擎包的类。")),
    /**
     * A class of the mod names a class or member of Java or the engine that mods may not use.
     */
    CODE_REFUSED("code.refused", texts("Not open to mods: {0}", "모드가 쓸 수 없음: {0}", "模组不能使用：{0}")),
    /**
     * A class of the mod names a class or member that this engine version does not have.
     */
    CODE_MISSING("code.missing", texts("Not in this engine: {0}", "이 엔진에 없음: {0}", "此引擎中没有：{0}")),
    /**
     * A class file of the mod cannot be read.
     */
    CODE_UNREADABLE("code.unreadable", texts("Unreadable class: {0}", "읽을 수 없는 클래스: {0}", "无法读取的类：{0}")),
    /**
     * The mod jar has no {@code sc4j-mod.json} at its root.
     */
    MANIFEST_MISSING("manifest.missing", texts("No sc4j-mod.json in the jar.", "jar에 sc4j-mod.json 없음.", "jar 中没有 sc4j-mod.json。")),
    /**
     * The manifest is not valid JSON, not a JSON object, or too large.
     */
    MANIFEST_SYNTAX("manifest.syntax", texts("sc4j-mod.json is not valid JSON.", "sc4j-mod.json JSON 오류.", "sc4j-mod.json 不是有效的 JSON。")),
    /**
     * A required field is missing.
     */
    FIELD_MISSING("field.missing", texts("Manifest field {0} missing.", "매니페스트 항목 {0} 없음.", "缺少清单字段 {0}。")),
    /**
     * A field has the wrong JSON type.
     */
    FIELD_TYPE("field.type", texts("Manifest field {0}: wrong type.", "매니페스트 항목 {0}: 형식 오류.", "清单字段 {0}：类型错误。")),
    /**
     * A field has a value of the right type that is not allowed, such as an empty text or a bad language name.
     */
    FIELD_VALUE("field.value", texts("Manifest field {0}: invalid value.", "매니페스트 항목 {0}: 값 오류.", "清单字段 {0}：值无效。")),
    /**
     * An object has a field the reader does not know, such as a misspelt key.
     */
    FIELD_UNKNOWN("field.unknown", texts("Unknown manifest field {0}.", "모르는 매니페스트 항목 {0}.", "未知的清单字段 {0}。")),
    /**
     * The manifest {@code format} is not supported.
     */
    FORMAT_UNSUPPORTED("format.unsupported", texts("Unsupported manifest format.", "지원하지 않는 매니페스트 형식.", "不支持的清单格式。")),
    /**
     * The mod {@code id} is not lower case letters, digits and single hyphens.
     */
    ID_SYNTAX("id.syntax", texts("Invalid mod id.", "잘못된 모드 id.", "模组 id 无效。")),
    /**
     * The mod {@code version} is not {@code major.minor.patch}.
     */
    VERSION_SYNTAX("version.syntax", texts("Invalid mod version.", "잘못된 모드 버전.", "模组版本无效。")),
    /**
     * The {@code engine} version is not {@code major.minor}.
     */
    ENGINE_SYNTAX("engine.syntax", texts("Invalid engine version in the manifest.", "매니페스트의 엔진 버전 오류.", "清单中的引擎版本无效。")),
    /**
     * The engine API version the runtime provides does not support the mod's {@code engine} version.
     */
    ENGINE_UNSUPPORTED("engine.unsupported", texts("Unsupported engine version.", "지원하지 않는 엔진 버전.", "不支持的引擎版本。")),
    /**
     * The {@code entry} is not a Java class name.
     */
    ENTRY_SYNTAX("entry.syntax", texts("Invalid entry class name.", "잘못된 진입 클래스 이름.", "入口类名无效。")),
    /**
     * An image the manifest names is not in the jar, is too large or is not a PNG file.
     */
    IMAGE_MISSING("image.missing", texts("Image {0} missing or not PNG.", "이미지 {0} 없음 또는 PNG 아님.", "图片 {0} 不存在或不是 PNG。")),
    /**
     * Two settings have the same key or shared name, a setting has the key of an engine setting, or {@code engineSettings} lists a key
     * twice.
     */
    SETTING_DUPLICATE("setting.duplicate", texts("Duplicate setting key {0}.", "설정 키 {0} 중복.", "设置键 {0} 重复。")),
    /**
     * A setting has an unknown {@code type} or a type that only code may declare.
     */
    SETTING_TYPE_UNKNOWN("setting.type.unknown", texts("Setting {0}: unknown type.", "설정 {0}: 알 수 없는 형식.", "设置 {0}：未知类型。")),
    /**
     * A setting definition is inconsistent, such as a {@code default} that fails its own checks or {@code min} above
     * {@code max}. The code also marks an {@code engineDefaults} or {@code engineSettings} key that names no engine setting.
     */
    SETTING_INVALID("setting.invalid", texts("Setting {0}: invalid definition.", "설정 {0}: 정의 오류.", "设置 {0}：定义无效。")),
    /**
     * A settings value file cannot be read, is not valid JSON or is not in the settings value format, or setting command line arguments do
     * not match the options.
     */
    VALUES_SYNTAX("values.syntax", texts("Saved settings unreadable, using defaults.", "저장된 설정을 읽을 수 없음, 기본값 사용.", "无法读取保存的设置，已使用默认值。")),
    /**
     * A required setting has no value and no default.
     */
    VALUE_REQUIRED("value.required", texts("{0}: required.", "{0}: 필수.", "{0}：必填。")),
    /**
     * A setting value has the wrong JSON type.
     */
    VALUE_TYPE("value.type", texts("{0}: wrong type.", "{0}: 형식 오류.", "{0}：类型错误。")),
    /**
     * A {@code directory} value names no directory.
     */
    VALUE_DIRECTORY("value.directory", texts("{0}: folder not found.", "{0}: 폴더 없음.", "{0}：找不到文件夹。")),
    /**
     * A {@code directory} value lacks a path that {@code check.contains} lists.
     */
    VALUE_CONTAINS("value.contains", texts("{0}: folder has no {1}.", "{0}: 폴더에 {1} 없음.", "{0}：文件夹中没有 {1}。")),
    /**
     * A {@code directory} value holds none of the paths that {@code check.containsAny} lists.
     */
    VALUE_CONTAINS_ANY("value.containsAny", texts("{0}: folder has none of {1}.", "{0}: 폴더에 {1} 중 하나도 없음.", "{0}：文件夹中没有 {1} 中的任何一个。")),
    /**
     * A {@code file} value names no file.
     */
    VALUE_FILE("value.file", texts("{0}: file not found.", "{0}: 파일 없음.", "{0}：找不到文件。")),
    /**
     * A {@code file} value does not have one of the {@code extensions}.
     */
    VALUE_EXTENSION("value.extension", texts("{0}: {1} file required.", "{0}: {1} 파일 필요.", "{0}：需要 {1} 文件。")),
    /**
     * A {@code choice} or {@code enum} value is not one of the options, or a key binding names an action the setting does not declare or
     * binds a key stroke twice.
     */
    VALUE_OPTION("value.option", texts("{0}: one of {1}.", "{0}: {1} 중 하나.", "{0}：须为 {1} 之一。")),
    /**
     * A number or a pair lies outside its minimum and maximum or is not finite, or a list has too few or too many elements.
     */
    VALUE_RANGE("value.range", texts("{0}: range {1}.", "{0}: 범위 {1}.", "{0}：范围 {1}。")),
    /**
     * A {@code string} value does not match the {@code pattern}.
     */
    VALUE_PATTERN("value.pattern", texts("{0}: does not match {1}.", "{0}: {1} 형식 아님.", "{0}：不符合 {1}。"));

    private static @NotNull LocalizedText texts(@NotNull String english, @NotNull String korean, @NotNull String chinese) {
        return LocalizedText.of(Map.of("en", english, "ko", korean, "zh", chinese));
    }


    private final @NotNull String code;
    private final @NotNull LocalizedText message;

    /**
     * Creates a {@link ProblemCode} instance.
     *
     * @param code    the stable code
     * @param message the localized message of the kind
     */
    ProblemCode(@NotNull String code, @NotNull LocalizedText message) {
        this.code    = code;
        this.message = message;
    }

    /**
     * @return the stable code, such as {@code field.missing}
     */
    public @NotNull String getCode() {
        return this.code;
    }

    /**
     * Returns the localized message of the kind, whose {@code {0}} is the subject of the problem or the label of its setting and whose
     * {@code {1}} is what the setting's checks expect, such as the options or the range.
     *
     * @return the localized message, such as {@code {0}: required.}
     */
    public @NotNull LocalizedText getMessage() {
        return this.message;
    }
}
