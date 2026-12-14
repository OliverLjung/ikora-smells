*** Settings ***

*** Test Cases ***
23_alias_dictionary
    &{opts}    Create Dictionary    alias=Tool
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${opts}[alias]
    ${result}    Run Keyword    ${opts}[alias].Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
