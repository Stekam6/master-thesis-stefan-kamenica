package staticDetection;

import staticDetection.loader.FileLoader;
import staticDetection.parsing.BuildFileParser;
import staticDetection.parsing.MavenPomParser;

import java.nio.file.Path;
import java.util.List;

public class Main {

    public static void main(String[] args) throws Exception {
        String folderPath = "filesToBeLoaded";
        List<Path> files = FileLoader.loadFiles(folderPath);

        System.out.println("Files loaded from " + folderPath);

       /* for (Path file: files) {
            System.out.println("File: " + file.getFileName());
            String content = FileLoader.readFile(file);
            System.out.println("---- Content ----");
            System.out.println(content);
            System.out.println("-----------------\n");
        }
        */
        BuildFileParser parser = new MavenPomParser();

        for (Path file : files) {
            System.out.println("Parsing file: " + file.getFileName());
            if (parser.supports(file)) {
                System.out.println("File is supported by parser: " + file.getFileName());
                parser.parse(file);
            } else {
                System.out.println("File is not supported by parser: " + file.getFileName());
            }
        }

    }
}