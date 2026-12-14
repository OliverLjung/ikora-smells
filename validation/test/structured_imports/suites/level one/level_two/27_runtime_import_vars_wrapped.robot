*** Settings ***

*** Variables ***

*** Test Cases ***
27_runtime_import_vars_wrapped
    Run Keyword    Import Variables    ../../../data files/dynamic.py    ../../../shared assets/res files
    Import Resource    ${RESOURCE}
    Shared Action
