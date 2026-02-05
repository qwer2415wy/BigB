#ifndef ACTOR_MANAGER_HPP
#define ACTOR_MANAGER_HPP

#include <string>
#include <vector>
#include <map>

struct ActorConfig {
    std::string name;
    
    // Assets with enable flags
    std::string introPath;
    bool introEnabled = false;

    std::string trailerPath;
    bool trailerEnabled = false;

    std::string barPath;
    bool barEnabled = false;

    std::vector<std::string> startKeywords;
    std::vector<std::string> endKeywords;
};

class ActorManager {
public:
    ActorManager();
    
    bool load(const std::string& filePath = "actors.json");
    bool save(const std::string& filePath = "actors.json");

    const std::vector<ActorConfig>& getActors() const { return m_actors; }
    void addActor(const ActorConfig& config);
    void updateActor(int index, const ActorConfig& config);
    void removeActor(int index);

private:
    std::vector<ActorConfig> m_actors;
    
    // Simple JSON parsing/serialization for ActorConfig
    // Since we don't have a library, I'll use simple string manipulation or we can just use the same regex trick.
};

#endif // ACTOR_MANAGER_HPP
