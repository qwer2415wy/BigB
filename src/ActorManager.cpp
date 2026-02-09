#include "ActorManager.hpp"
#include "json.hpp"
#include <fstream>
#include <filesystem>
#include <windows.h>
#include <iostream>

using json = nlohmann::json;
namespace fs = std::filesystem;

static std::string getAppRelativePath(const std::string& fileName) {
    wchar_t buffer[MAX_PATH];
    GetModuleFileNameW(NULL, buffer, MAX_PATH);
    fs::path exePath(buffer);
    return (exePath.parent_path() / fileName).string();
}

// Serialization helpers
void to_json(json& j, const AssetConfig& a) {
    j = json{{"name", a.name}, {"path", a.path}, {"text", a.text}, {"fontSize", a.fontSize},
             {"type", (int)a.type}, {"placement", (int)a.placement}, 
             {"x", a.x}, {"y", a.y}, {"fadeIn", a.fadeIn}, {"fadeOut", a.fadeOut}, 
             {"overlapNext", a.overlapNext}, {"enabled", a.enabled}, 
             {"width", a.width}, {"height", a.height},
             {"layer", a.layer}, {"randomInsert", a.randomInsert},
             {"startTime", a.startTime}, {"endTime", a.endTime}};
}

void from_json(const json& j, AssetConfig& a) {
    j.at("name").get_to(a.name);
    j.at("path").get_to(a.path);
    if (j.contains("text")) j.at("text").get_to(a.text);
    if (j.contains("fontSize")) j.at("fontSize").get_to(a.fontSize);
    if (j.contains("type")) a.type = (AssetType)j.at("type").get<int>();
    a.placement = (AssetPlacement)j.at("placement").get<int>();
    j.at("x").get_to(a.x);
    j.at("y").get_to(a.y);
    j.at("fadeIn").get_to(a.fadeIn);
    j.at("fadeOut").get_to(a.fadeOut);
    j.at("overlapNext").get_to(a.overlapNext);
    j.at("enabled").get_to(a.enabled);
    if (j.contains("width")) j.at("width").get_to(a.width);
    if (j.contains("height")) j.at("height").get_to(a.height);
    if (j.contains("layer")) j.at("layer").get_to(a.layer);
    j.at("randomInsert").get_to(a.randomInsert);
    if (j.contains("startTime")) j.at("startTime").get_to(a.startTime);
    if (j.contains("endTime")) j.at("endTime").get_to(a.endTime);
}

void to_json(json& j, const ActorConfig& a) {
    j = json{{"name", a.name}, {"assets", a.assets}, 
             {"startKeywords", a.startKeywords}, {"endKeywords", a.endKeywords}};
}

void from_json(const json& j, ActorConfig& a) {
    j.at("name").get_to(a.name);
    j.at("assets").get_to(a.assets);
    j.at("startKeywords").get_to(a.startKeywords);
    j.at("endKeywords").get_to(a.endKeywords);
}

ActorManager::ActorManager() {}

bool ActorManager::load(const std::string& fileName) {
    std::string path = getAppRelativePath(fileName);
    std::cout << "[ActorManager] Loading from: " << path << std::endl;
    std::ifstream f(path);
    if (!f.is_open()) {
        if (m_actors.empty()) {
            ActorConfig def; def.name = "Default Actor";
            def.startKeywords = {"3", "2", "三", "二"};
            def.endKeywords = {"掰掰", "再見", "Bye", "謝謝"};
            m_actors.push_back(def);
        }
        return false;
    }
    try {
        json j; f >> j;
        m_actors = j.get<std::vector<ActorConfig>>();
        std::cout << "[ActorManager] Loaded " << m_actors.size() << " actors." << std::endl;
        return true;
    } catch (...) { return false; }
}

bool ActorManager::save(const std::string& fileName) {
    std::string path = getAppRelativePath(fileName);
    std::cout << "[ActorManager] Saving to: " << path << std::endl;
    std::ofstream f(path);
    if (!f.is_open()) return false;
    json j = m_actors;
    f << j.dump(4);
    std::cout << "[ActorManager] Save complete." << std::endl;
    return true;
}

void ActorManager::addActor(const ActorConfig& config) { m_actors.push_back(config); }
void ActorManager::updateActor(int index, const ActorConfig& config) { if (index >= 0 && index < (int)m_actors.size()) m_actors[index] = config; }
void ActorManager::removeActor(int index) { if (index >= 0 && index < (int)m_actors.size()) m_actors.erase(m_actors.begin() + index); }
