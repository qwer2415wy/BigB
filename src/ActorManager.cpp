#include "ActorManager.hpp"
#include <fstream>
#include <iostream>
#include <sstream>
#include <regex>
#include <windows.h>
#include <filesystem>

namespace fs = std::filesystem;

static std::string getAppRelativePath(const std::string& fileName) {
    wchar_t buffer[MAX_PATH];
    GetModuleFileNameW(NULL, buffer, MAX_PATH);
    fs::path exePath(buffer);
    return (exePath.parent_path() / fileName).string();
}

ActorManager::ActorManager() {
}

bool ActorManager::load(const std::string& fileName) {
    std::string fullPath = getAppRelativePath(fileName);
    std::ifstream file(fullPath);
    if (!file.is_open()) return false;

    std::stringstream ss;
    ss << file.rdbuf();
    std::string content = ss.str();
    file.close();

    m_actors.clear();

    std::regex actorRegex(R"raw(\{\s*"name":\s*"(.*?)",\s*"intro":\s*"(.*?)",\s*"trailer":\s*"(.*?)",\s*"bar":\s*"(.*?)")raw");
    
    auto begin = std::sregex_iterator(content.begin(), content.end(), actorRegex);
    auto end = std::sregex_iterator();

    for (std::sregex_iterator i = begin; i != end; ++i) {
        std::smatch match = *i;
        ActorConfig config;
        config.name = match[1].str();
        config.introPath = match[2].str();
        config.introEnabled = !config.introPath.empty() && fs::exists(config.introPath);
        config.trailerPath = match[3].str();
        config.trailerEnabled = !config.trailerPath.empty() && fs::exists(config.trailerPath);
        config.barPath = match[4].str();
        config.barEnabled = !config.barPath.empty() && fs::exists(config.barPath);
        config.startKeywords = {"3", "2", "1"};
        config.endKeywords = {"掰掰", "再見", "Bye"};
        m_actors.push_back(config);
    }

    if (m_actors.empty()) {
        ActorConfig def;
        def.name = "Default Actor";
        def.introPath = "";
        def.introEnabled = false;
        def.trailerPath = "";
        def.trailerEnabled = false;
        def.barPath = "";
        def.barEnabled = false;
        def.startKeywords = {"3", "2", "1", "三", "二", "一", "Three", "Two", "One", "start", "開始"};
        def.endKeywords = {"掰掰", "再見", "Bye", "謝謝"};
        m_actors.push_back(def);
    }

    return true;
}

// Helper to escape backslashes for JSON
static std::string escapePath(const std::string& path) {
    std::string out;
    for (char c : path) {
        if (c == '\\') out += "\\\\";
        else out += c;
    }
    return out;
}

bool ActorManager::save(const std::string& fileName) {
    std::string fullPath = getAppRelativePath(fileName);
    std::ofstream file(fullPath);
    if (!file.is_open()) return false;

    file << "[\n";
    for (size_t i = 0; i < m_actors.size(); ++i) {
        const auto& a = m_actors[i];
        file << "  {\n";
        file << "    \"name\": \"" << a.name << "\",\n";
        file << "    \"intro\": \"" << escapePath(a.introPath) << "\",\n";
        file << "    \"trailer\": \"" << escapePath(a.trailerPath) << "\",\n";
        file << "    \"bar\": \"" << escapePath(a.barPath) << "\"\n";
        file << "  }" << (i == (m_actors.size() - 1) ? "" : ",") << "\n";
    }
    file << "]\n";
    
    return true;
}

void ActorManager::addActor(const ActorConfig& config) {
    m_actors.push_back(config);
}

void ActorManager::updateActor(int index, const ActorConfig& config) {
    if (index >= 0 && index < (int)m_actors.size()) {
        m_actors[index] = config;
    }
}

void ActorManager::removeActor(int index) {
    if (index >= 0 && index < (int)m_actors.size()) {
        m_actors.erase(m_actors.begin() + index);
    }
}
