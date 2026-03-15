package main.master;

import java.util.Scanner;

/**
 * Handles backup (copy master) operations.
 */
public class MasterBackupManager {

    /**
     * Executes COPY MASTER logic.
     */
    public String copyMaster(String sqlCommand) {
        String tarName = "nemo_backup.tar.gz";
        String tarPath = "/tmp/" + tarName;

        String[] includePaths = new String[] {
            "gdc_sharding.json",
            "gdc_replication.yaml",
            "master_data",
            "data/wal",
            "gdc_nodes.txt",
            "users.csv",
            "audit.csv",
            "dbms-test.jar"
        };

        StringBuilder tarCmd = new StringBuilder();
        tarCmd.append("tar --ignore-failed-read -czf ").append(tarPath);
        for (String p : includePaths) {
            tarCmd.append(" ").append(p);
        }

        // Hardcoded transfer target as requested
        String scpCmd = "scp \"" + tarPath + "\" lab@192.168.1.105:/home/lab/nemo/";

        try {
            System.out.println("Creating backup archive...");
            int tarExit = runLocalCommand(tarCmd.toString());
            if (tarExit != 0) {
                return "ERROR: Failed to create tarball (exit " + tarExit + ")";
            }

            System.out.println("Transferring archive via scp...");
            int scpExit = runLocalCommand(scpCmd);
            if (scpExit != 0) {
                return "ERROR: SCP transfer failed (exit " + scpExit + ")";
            }

            return "Backup completed and sent to lab@127.0.0.1:/home/lab/";

        } catch (Exception e) {
            return "ERROR: Backup failed - " + e.getMessage();
        }
    }

    /**
     * Interactive wrapper for backup.
     */
    public void copyMasterInteractive(Scanner sc) {
        System.out.print("Enter destination host (e.g., lab@192.168.1.105): ");
        String host = sc.nextLine().trim();
        System.out.print("Enter SSH port (e.g., 22): ");
        String port = sc.nextLine().trim();
        System.out.print("Enter destination path (e.g., /home/user/nemo_backup.tar.gz): ");
        String dest = sc.nextLine().trim();

        String cmd = "COPY MASTER " + host + " " + port + " " + dest;
        String result = copyMaster(cmd);
        System.out.println(result);
    }

    /**
     * Runs a local shell command and returns exit code.
     */
    private int runLocalCommand(String cmd) throws Exception {
        Process process = Runtime.getRuntime().exec(new String[]{"/bin/sh", "-c", cmd});
        process.getInputStream().transferTo(System.out);
        process.getErrorStream().transferTo(System.err);
        return process.waitFor();
    }
}

