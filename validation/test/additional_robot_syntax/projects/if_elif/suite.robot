*** Test Cases ***
Import if_elif
    IF    ${False}
        No Operation
    ELSE IF    ${True}
        Import Resource    action.resource
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
