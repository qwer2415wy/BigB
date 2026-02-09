#ifndef ACTOR_MANAGER_HPP
#define ACTOR_MANAGER_HPP

#include <string>
#include <vector>

enum class AssetPlacement {
    BEFORE_PREVIEW,     // 預告前
    BEFORE_MAIN_FEATURE,// 正片前 (如果有預告則是兩者之間)
    AFTER_MAIN,         // 結尾
    ALWAYS_ON_TOP,      // 全局疊加 (如 Bar)
    DURING_PREVIEW,     // 預告期間疊加
    DURING_MAIN,        // 正片期間疊加
    CUSTOM              // 客製化時間 (僅在正片顯示)
};

enum class AssetType {
    MEDIA,
    TEXT
};

struct AssetConfig {
    std::string name;
    std::string path; // For MEDIA: file path; For TEXT: font path
    std::string text; // For TEXT
    int fontSize = 60;
    AssetType type = AssetType::MEDIA;
    AssetPlacement placement = AssetPlacement::BEFORE_MAIN_FEATURE;
    int x = 0;
    int y = 0;
    float fadeIn = 0.0f;
    float fadeOut = 0.0f;
    float overlapNext = 0.0f; 
    int width = 0;  // Real asset width
    int height = 0; // Real asset height
    bool enabled = true;
    int layer = 0;
    bool randomInsert = false;
    float startTime = -1.0f; // Relative to segment start, -1 means always
    float endTime = -1.0f;
};

struct ActorConfig {
    std::string name;
    std::vector<AssetConfig> assets;
    std::vector<std::string> startKeywords;
    std::vector<std::string> endKeywords;
};

class ActorManager {
public:
    ActorManager();
    bool load(const std::string& fileName = "actors.json");
    bool save(const std::string& fileName = "actors.json");

    std::vector<ActorConfig>& getActors() { return m_actors; }
    void addActor(const ActorConfig& config);
    void updateActor(int index, const ActorConfig& config);
    void removeActor(int index);

private:
    std::vector<ActorConfig> m_actors;
};

#endif
