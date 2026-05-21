# Master Thesis Stefan Kamenica

## Overview 

The thesis will focus on the reliability of CI/CD pipelines. The anti-pattern to detect is *unpinned version* or *fuzzy versioning*, which is the (bad) practice of not specifying a version for a dependency, or sub-specifying it (e.g., 5.4 instead of 5.4.2).

Given the many type of dependencies present in software, the thesis will focus on code libraries. The goal is to develop a tool that, given a software and its CI/CD configuration files, determines automatically which libraries versions are underspecified. 

## Steps

- Familiarize with the concept of *version pinning* by reading scientific and grey literature about it
- Recognize what research has already covered and confirm the research gap
- Familiarize with the scientific methodologies for parsing software, mining repositories, and evaluate a software tool
- Develop the tool to recognize the anti-pattern:
    - Start by taking as blueprints other works' software
    - Select initial programming languages to investigate (later expand). Note that starting with at least 2 programming languages is preferable because they push to make the logic more language-agnostic rather than starting with only 1 and then expanding to more
    - Select initial CI/CD technology to investigate (later expand)
    - Continuously develop the tool for static detection
    - Play with SBOM tools to see if any is suitable for dynamic detection
- Build and label a dataset of projects to test the tool's accuracy
- Test the tool and improve the logic if necessary
- Introduce LLMs in the tool logic (they should be pickable as a detection option) 

## Tool required functionalities

1. parsing the requirements file for multiple programming languages to list the dependencies with the declared versions
2. parsing the CI/CD configuration files for multiple CI/CD technologies, and detecting the installation commands of multiple programming languages (e.g. ´pip install´)
3. from inside a container, listing the installed code libraries (dynamically), with the installed versions, either with existing SBOM tools or with own logic (e.g. ´pip freeze´)
4. detect the anti-pattern for each declared library
5. runnable locally on a select repository for static detections
6. runnable in a CI/CD pipeline for dynamic detections

Note: 
- the parsing of requirement files could be either *strict* or *loose*. Strict means either using an existing parser or developing a custom parser which maps the file to metamodels (which will not be complete, but only for what's necessary). Loose means not using a parser, but instead going line by line and using a more heuristic approach.
- installed dependencies are always more than declared ones, so it is important to check the versions of only declared dependencies
- the dynamic logic should be employable inside CI/CD pipelines: a job is run, and before finishing, the tool outputs which libraries are underspecified based on the container's installed dependencies
- Dependencies can also be declared in ranges (still an anti-pattern)

## Tool (Potential) Inner Workings

- Have a simple parser for each requirement file 
- Have a simple parser for each CI/CD configuration file (mapping to a metamodel)
- List the dynamic dependencies (using an external tool, or with custom logic) through terminal commands
- Statically detect (with heuristics, or contacting the package platform API) the anti-pattern  
- Dynamically detect (with comparisons) the anti-pattern
- Query an LLM to detect the anti-pattern, with either raw info (source files) or parsed info

## Initial References

About version pinning:
- **Configuration Smells in Continuous Delivery Pipelines: A Linter and a Six-Month Study on GitLab** [1]
- **DepOwl: Detecting Dependency Bugs to Prevent Compatibility Failures** (also with their tool) [2]
- **Meta-Maintanance for Dockerfiles: Are We There Yet?** [3]

About CI/CD tools:
- **Configuration Smells in Continuous Delivery Pipelines: A Linter and a Six-Month Study on GitLab** [1]
- **BuildSonic: Detecting and Repairing Performance-Related Configuration Smells for Continuous Integration Builds** [4]
- **Use and Misuse of Continuous Integration Features: An Empirical Study of Projects That (Mis)Use Travis CI** [5]
- **Accelerating Continuous Integration by Caching Environments and Inferring Dependencies** [6]

Others:
- **Build Optimization: A Systematic Literature Review** [7]: useful to gather more interesting papers


## Important Notes

- It's fundamental to focus on clean coding (proper naming, utility functions) since the thesis is development-oriented
- It's fundamental to document every relevant decision, even if technical. This is because, although the thesis is supervised, it is still the student's thesis, and therefore the student should take many decisions on his own. Nevertheless, the supervisor must be able to understand *why* something was done. Example of decisions are:
    - why do we ignore the unpinned version for certain libraries (see [1])
    - why do we consider these specific build tools (e.g. npm) and avoid others (for instance based on popularity)
- It's fundamental to save the references for each detail (e.g., an API call)