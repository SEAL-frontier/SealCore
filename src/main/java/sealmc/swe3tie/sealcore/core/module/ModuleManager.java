package sealmc.swe3tie.sealcore.core.module;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.hook.Hook;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/**
 * Registers modules and drives their lifecycle in dependency order. A module that throws is marked
 * {@link ModuleState#FAILED} and released; every other module keeps running.
 */
public final class ModuleManager {

    private final SealCore core;
    private final Object lifecycleLock = new Object();
    private final Map<String, SealModule> modules = new LinkedHashMap<>();
    private final Map<String, String> lastError = new LinkedHashMap<>();
    private Map<String, String> lastSyncErrors = Map.of();
    private volatile List<String> order = List.of();
    private boolean frozen;

    public ModuleManager(@NotNull SealCore core) {
        this.core = core;
    }

    public void register(@NotNull SealModule module) {
        synchronized (this.lifecycleLock) {
            if (this.frozen) {
                throw new IllegalStateException("Cannot register module '" + module.id() + "' after freeze()");
            }
            if (this.modules.putIfAbsent(module.id().toLowerCase(Locale.ROOT), module) != null) {
                throw new IllegalStateException("Duplicate module id: " + module.id());
            }
        }
    }

    /** Computes the enable order and registers module commands before lifecycle freezes. */
    public void freeze() {
        synchronized (this.lifecycleLock) {
            Map<String, Set<String>> graph = new LinkedHashMap<>();
            this.modules.forEach((id, module) -> {
                Set<String> deps = new LinkedHashSet<>();
                for (String dep : module.dependsOn()) {
                    if (dep != null && !dep.isBlank()) deps.add(dep.toLowerCase(Locale.ROOT));
                }
                graph.put(id, deps);
            });
            this.order = List.copyOf(ModuleGraph.order(graph));
            this.frozen = true;
            for (String id : this.order) {
                this.modules.get(id).registerCommands();
            }
        }
    }

    /** Applies config.yml toggles to every module, in dependency order. Also used on reload. */
    public void sync() {
        boolean changed = false;
        Map<String, String> syncErrors = new LinkedHashMap<>();
        synchronized (this.lifecycleLock) {
            for (String id : this.order) {
                SealModule module = this.modules.get(id);
                changed |= this.apply(module, false);
                if (module.state() == ModuleState.FAILED || (module.isActive() && this.lastError.containsKey(id))) {
                    String err = this.lastError.get(id);
                    if (err != null) syncErrors.put(module.id(), err);
                }
            }
            this.lastSyncErrors = Collections.unmodifiableMap(syncErrors);
        }
        if (changed) this.core.commands().refreshOnlinePlayers();
    }

    /** Module errors encountered during the most recent {@link #sync()} call. */
    @NotNull
    public Map<String, String> lastSyncErrors() {
        synchronized (this.lifecycleLock) {
            return this.lastSyncErrors;
        }
    }

    public void disableAll() {
        synchronized (this.lifecycleLock) {
            for (int i = this.order.size() - 1; i >= 0; i--) {
                SealModule module = this.modules.get(this.order.get(i));
                if (module.isActive()) module.disable();
                module.setState(ModuleState.DISABLED);
                this.lastError.remove(module.id().toLowerCase(Locale.ROOT));
            }
        }
    }

    @NotNull
    public Collection<SealModule> all() {
        return this.order.stream().map(this.modules::get).toList();
    }

    @Nullable
    public SealModule find(@NotNull String id) {
        return this.modules.get(id.toLowerCase(Locale.ROOT));
    }

    @Nullable
    public String lastError(@NotNull String id) {
        synchronized (this.lifecycleLock) {
            return this.lastError.get(id.toLowerCase(Locale.ROOT));
        }
    }

    /** Force-enables one module (ignoring its config.yml toggle). @return error text or null */
    @Nullable
    public String enable(@NotNull SealModule module) {
        boolean changed;
        String failure;
        synchronized (this.lifecycleLock) {
            if (module.isActive()) return null;
            changed = this.apply(module, true);
            failure = module.isActive() ? null : this.describeFailure(module);
        }
        if (changed) this.core.commands().refreshOnlinePlayers();
        return failure;
    }

    /** Disables one module and any module that depends on it. */
    public void disable(@NotNull SealModule module) {
        boolean changed;
        synchronized (this.lifecycleLock) {
            changed = this.disableInternal(module, false);
        }
        if (changed) this.core.commands().refreshOnlinePlayers();
    }

    /** Reloads one active module's config. @return error text or null */
    @Nullable
    public String reload(@NotNull SealModule module) {
        boolean changed;
        String failure;
        synchronized (this.lifecycleLock) {
            changed = this.apply(module, true);
            String id = module.id().toLowerCase(Locale.ROOT);
            failure = (!module.isActive() || this.lastError.containsKey(id)) ? this.describeFailure(module) : null;
        }
        if (changed) this.core.commands().refreshOnlinePlayers();
        return failure;
    }

    // -------------------------------------------------------------------------------------------

    private boolean disableInternal(@NotNull SealModule module, boolean dependentsOnly) {
        boolean changed = false;
        List<SealModule> affected = new ArrayList<>();
        for (int i = this.order.size() - 1; i >= 0; i--) {
            SealModule candidate = this.modules.get(this.order.get(i));
            if ((!dependentsOnly && candidate == module) || this.dependsTransitively(candidate, module)) {
                affected.add(candidate);
            }
        }
        for (SealModule m : affected) {
            boolean wasActive = m.isActive();
            if (wasActive) {
                m.disable();
                changed = true;
            }
            m.setState(ModuleState.DISABLED);
            this.lastError.remove(m.id().toLowerCase(Locale.ROOT));
        }
        return changed;
    }

    private boolean apply(SealModule module, boolean ignoreToggle) {
        String id = module.id().toLowerCase(Locale.ROOT);
        boolean wasActive = module.isActive();
        boolean wanted = ignoreToggle || this.core.settings().isModuleEnabled(id);

        if (!wanted) {
            if (wasActive) {
                this.disableInternal(module, true);
                module.disable();
            }
            module.setState(ModuleState.DISABLED);
            this.lastError.remove(id);
            return wasActive;
        }

        for (Hook hook : module.requiredHooks()) {
            if (!this.core.hooks().isAvailable(hook)) {
                if (wasActive) {
                    this.disableInternal(module, true);
                    module.disable();
                }
                module.setState(ModuleState.MISSING_HOOK);
                this.lastError.put(id, hook.pluginName());
                this.core.getLogger().warning("Module '" + module.id() + "' skipped: requires " + hook.pluginName());
                return wasActive;
            }
        }

        for (String dep : module.dependsOn()) {
            SealModule dependency = this.modules.get(dep.toLowerCase(Locale.ROOT));
            if (dependency == null || !dependency.isActive()) {
                if (wasActive) {
                    this.disableInternal(module, true);
                    module.disable();
                }
                module.setState(ModuleState.MISSING_DEPENDENCY);
                this.lastError.put(id, dep);
                this.core.getLogger().warning("Module '" + module.id() + "' skipped: requires module '" + dep + "'");
                return wasActive;
            }
        }

        try {
            if (wasActive) {
                module.reload();
            } else {
                module.enable();
                this.core.getLogger().info("Enabled module '" + module.id() + "'");
            }
            this.lastError.remove(id);
            return !wasActive && module.isActive();
        } catch (ConfigException e) {
            String message = String.valueOf(e.getMessage());
            this.lastError.put(id, message);
            if (wasActive) {
                // Keep the running module alive with its previous valid config when a reload edit has broken YAML.
                this.core.getLogger().warning("Module '" + module.id() + "' reload failed (keeping previous config): " + message);
                return false;
            }
            module.release();
            module.setState(ModuleState.FAILED);
            this.core.getLogger().log(Level.SEVERE, "Module '" + module.id() + "' failed: " + message, e);
            this.disableInternal(module, true);
            return false;
        } catch (Exception | LinkageError e) {
            if (wasActive) {
                this.disableInternal(module, true);
                module.disable();
            } else {
                module.release();
                this.disableInternal(module, true);
            }
            module.setState(ModuleState.FAILED);
            this.lastError.put(id, String.valueOf(e.getMessage()));
            this.core.getLogger().log(Level.SEVERE, "Module '" + module.id() + "' failed: " + e.getMessage(), e);
            return wasActive;
        }
    }

    private boolean dependsTransitively(SealModule module, SealModule target) {
        return this.dependsTransitively(module, target, new HashSet<>());
    }

    private boolean dependsTransitively(SealModule module, SealModule target, Set<SealModule> visited) {
        if (!visited.add(module)) return false;
        for (String dep : module.dependsOn()) {
            SealModule d = this.modules.get(dep.toLowerCase(Locale.ROOT));
            if (d == null) continue;
            if (d == target || this.dependsTransitively(d, target, visited)) return true;
        }
        return false;
    }

    private String describeFailure(SealModule module) {
        String error = this.lastError.get(module.id().toLowerCase(Locale.ROOT));
        return error == null ? module.state().name() : error;
    }
}
