*** Test Cases ***
Import for_tuple
    FOR    ${x}    IN    one
        IF    $x.startswith("o")
            Import Resource    action.resource
        END
    END
    ${result}=    Resource Marker
    Should Be Equal    ${result}    OK
