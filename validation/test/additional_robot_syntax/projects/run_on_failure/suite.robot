*** Test Cases ***
Import run_on_failure
    Run Keyword And Ignore Error    Import Resource    action.resource
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
