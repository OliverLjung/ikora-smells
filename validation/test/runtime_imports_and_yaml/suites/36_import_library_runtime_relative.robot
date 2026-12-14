*** Settings ***

*** Test Cases ***
36_import_library_runtime_relative
    ${path}    Set Variable    ${CURDIR}/../shared/nested/tool.py
    Import Library    ${path}    AS    Tool
    Run Keyword    Tool.Perform Task
*** Keywords ***
tools/do_thing
    No Operation
