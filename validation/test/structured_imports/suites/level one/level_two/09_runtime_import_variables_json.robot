*** Settings ***

*** Test Cases ***
09_runtime_import_variables_json
    Import Variables    ../../../data files/nested.json
    Import Resource    ../${PATHS}[resource]
    Shared Action
