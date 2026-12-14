*** Settings ***

*** Variables ***

*** Test Cases ***
25_for_loop_imports
    FOR    ${file}    IN    keywords.resource    second.resource
        Import Resource    ../../../shared assets/res files/${file}
    END
    Shared Action
    Second Action
