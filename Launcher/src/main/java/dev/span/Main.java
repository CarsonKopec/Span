package dev.span;

import dev.span.network.Sender;
import dev.span.network.Receiver;

public class Main {
    static void main(String[] args) throws Exception {
        if (args.length == 0) {
            printHelp();
            return;
        }

        boolean sender = false;
        boolean receiver = false;

        for (String arg : args) {
            if (arg.equalsIgnoreCase("--sender")) sender = true;
            if (arg.equalsIgnoreCase("--receiver")) receiver = true;
        }

        if (sender == receiver) {
            System.err.println("You must specify exactly one of --sender or --receiver");
            printHelp();
            return;
        }


        if (sender) {
            Sender.run(args);
        } else {
            Receiver.run(args);
        }
    }

    private static void printHelp() {
        System.out.println("""
            Usage:
              java -jar span.jar --sender   [options]
              java -jar span.jar --receiver [options]

            Examples:
              java -jar span.jar --sender --host 192.168.1.50 --port 5000
              java -jar span.jar --receiver --port 5000
        """);
    }
}
