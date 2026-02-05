#include "ActorManager.hpp"
#include <fstream>
#include <filesystem>
#include <windows.h>

namespace fs = std::filesystem;

static std::string getAppRelativePath(const std::string& fileName) {
    wchar_t buffer[MAX_PATH];
    GetModuleFileNameW(NULL, buffer, MAX_PATH);
    fs::path exePath(buffer);
    return (exePath.parent_path() / fileName).string();
}

ActorManager::ActorManager() {}

bool ActorManager::load(const std::string& fileName) {
    // Simplified JSON mock for brevity, real app would use a JSON lib
    // For now, initializing with defaults if file not found
    if (m_actors.empty()) {
        ActorConfig def;
        def.name = "Default Actor";
        def.startKeywords = {"3", "2", "三", "二"};
        def.endKeywords = {"掰掰", "再見", "Bye", "謝謝"};
        m_actors.push_back(def);
    }
    return true;
}

bool ActorManager::save(const std::string& fileName) {
    return true; // Simplified
}

void ActorManager::addActor(const ActorConfig& config) { m_actors.push_back(config); }
void ActorManager::updateActor(int index, const ActorConfig& config) { if (index >= 0 && index < (int)m_actors.size()) m_actors[index] = config; }
void ActorManager::removeActor(int index) { if (index >= 0 && index < (int)m_actors.size()) m_actors.erase(m_actors.begin() + index); }