package main.master;

import java.util.Collection;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Encapsulates fragment-aware health/sync validation.
 */
public class ShardHealthService {

    public String validateNodesHealthy(Collection<String> nodeIds,
                                       NodeRegistry nodeRegistry,
                                       Map<String, Long> masterSequences) {
        for (String nodeId : nodeIds) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) {
                return "ERROR: Node '" + nodeId + "' is not registered.";
            }
            nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, k -> true);
            if (!node.isHealthy()) {
                return "ERROR: Node '" + nodeId + "' is unhealthy.";
            }
            if (!node.isInSync()) {
                return "ERROR: Node '" + nodeId + "' is out of sync with master WAL.";
            }
        }
        return null;
    }

    public String validateNodesHealthyForFragment(String database,
                                                  String tableName,
                                                  String nodeId,
                                                  Map<String, Long> masterSequences,
                                                  NodeRegistry nodeRegistry) {
        NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
        if (node == null) {
            return "ERROR: Node '" + nodeId + "' is not registered.";
        }
        Predicate<String> filter = key -> {
            if (!key.startsWith(database + "." + tableName)) {
                return true;
            }
            int idx = key.indexOf("__");
            if (idx < 0) {
                return true;
            }
            String fragment = key.substring(idx + 2);
            if (fragment.startsWith(nodeId + "_")) {
                return true;
            }
            return fragment.equals(nodeId);
        };
        nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, filter);
        if (!node.isHealthy()) {
            return "ERROR: Node '" + nodeId + "' is unhealthy.";
        }
        if (!node.isInSync()) {
            return "ERROR: Node '" + nodeId + "' is out of sync with master WAL.";
        }
        return null;
    }

    public String validateNodesHealthyForShardNodes(String database,
                                                    String tableName,
                                                    Collection<String> nodeIds,
                                                    Map<String, Long> masterSequences,
                                                    NodeRegistry nodeRegistry) {
        for (String nodeId : nodeIds) {
            NodeRegistry.NodeInfo node = nodeRegistry.getNode(nodeId);
            if (node == null) {
                return "ERROR: Node '" + nodeId + "' is not registered.";
            }
            Predicate<String> filter = key -> {
                if (!key.startsWith(database + "." + tableName)) {
                    return true;
                }
                int idx = key.indexOf("__");
                if (idx < 0) {
                    return true;
                }
                String fragment = key.substring(idx + 2);
                if (fragment.startsWith(nodeId + "_")) {
                    return true;
                }
                return fragment.equals(nodeId);
            };
            nodeRegistry.checkNodeHealthWithSequences(node, masterSequences, filter);
            if (!node.isHealthy()) {
                return "ERROR: Node '" + nodeId + "' is unhealthy.";
            }
            if (!node.isInSync()) {
                return "ERROR: Node '" + nodeId + "' is out of sync with master WAL.";
            }
        }
        return null;
    }
}

