*** Settings ***
Library    helper.py
*** Test Cases ***
Import runtime_library_value
    ${path}=    Resource Path
    Import Resource    ${path}
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
