# Ikora Smells

Ikora Smells detects test smells in Robot Framework projects. This fork builds the merged Ikora Core sources in the same Maven project and supports modern Robot syntax, suite-aware keyword resolution, and automatic library metadata.

## Build and test

Use JDK 17 or later and Maven 3.6 or later. For Libdoc integration tests, install Robot Framework into a Python 3.10 or later virtual environment and tell Maven which interpreter to use.

```sh
python -m pip install 'robotframework>=7.5.1,<7.6'
mvn -Pstandalone -Dikora.testPython=/path/to/venv/bin/python -Dikora.libdoc.python=/path/to/venv/bin/python package
```

On Windows, use the venv's `Scripts/python.exe`. The standalone JAR appears under `target/` with an `-all.jar` suffix.

The Java tests include focused Robot fixtures. Optional integrations accept paths via `ikora.ozone`, `ikora.testKubeSite`, and `ikora.testPublicLibrarySite`.

## Run the history workflow

The optional history workflow and its Python dependencies live in [analysis/](analysis/README.md).

## License

Code is under the [Apache License 2.0](LICENSE.txt). See [NOTICE](NOTICE) for attribution.
