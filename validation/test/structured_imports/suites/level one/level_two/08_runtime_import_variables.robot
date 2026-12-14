*** Settings ***

*** Test Cases ***
08_runtime_import_variables
    Import Variables    ../../../data files/dynamic.py    ../../../shared assets/res files
    Import Resource    ${RESOURCE}
    Shared Action
