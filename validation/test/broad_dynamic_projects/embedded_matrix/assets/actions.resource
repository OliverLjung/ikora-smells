*** Settings ***
Variables    data/config.yaml
Variables    data/config.json
*** Keywords ***
Check ${type} Something ${arg}
    Should Be Equal    ${type}    System
    Should Be Equal    ${arg}    abc_foo
