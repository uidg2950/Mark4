#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
String parsing_rule = 'subaru'
def properties_file = "${env.JOB_BASE_NAME}.properties"

// Nodes
def build_node = 'dpvx024x'

// Git
def checkout_to
def checkout_to_conmod
def clone_timeout_minutes = 30

// telematics-cm
def devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'conmod-cm'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// conmod-cm
def conmod_devel_branch = 'master'
def conmod_remote = 'buic-scm:p1/project/common/conmod-cm'

// Environment
def filter = ''
def stash_name = 'build-properties'
def warnings_only = 'false'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'DELIVERY_TYPE=' + params.DELIVERY_TYPE,
    'BASELINE_NAME=' + params.BASELINE_NAME,
    'ETF_URL=' + params.ETF_URL,
    'EXTRAS=' + params.EXTRAS,
    'COMMENTS=' + params.COMMENTS,
    'SEND_TO=' + params.SEND_TO,
/* From gerrit trigger*/
/* From script */
    'FILTER=' + filter,
    'WARNINGS_ONLY=' + warnings_only,
]

/* Main Execution */
node(build_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    checkout_to_conmod = "${checkout_to}/conmod-cm"
    parsing_rule_path = "${checkout_to}/config/parsing/${parsing_rule}"

    deleteDir()   /* Cleaning for Next Execution */

    try {
        timestamps {
            sh "touch ${workspace}/$properties_file"

            // conmod-cm -> .launchers/conmod-cm
            checkout([
                $class: 'GitSCM',
                    branches: [[name: "${conmod_devel_branch}"]],
                    userRemoteConfigs: [[url: "${conmod_remote}", credentialsId: "${credentials}"]],
                    extensions: [
                        [
                            $class: 'CloneOption',
                            depth: 0, noTags: true,
                            reference: '',
                            shallow: true,
                            timeout: clone_timeout_minutes
                        ],
                        [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to_conmod}"],
                    ],
                ]
            )

            //***********************************************/
            stage('Send Notification')
            //***********************************************/
            {
                env_list.add('WORKSPACE=' + workspace)
                withEnv(env_list) {
                    sh("python3 ${checkout_to_conmod}/delivery/conmod_email_generator.py '${params.BASELINE_NAME}' '${params.DELIVERY_TYPE}' ''${params.ETF_URL}'' '${params.EXTRAS}' '${params.COMMENTS}' '${params.SEND_TO}'")
                    save_environment(workspace, properties_file, stash_name)
                } /* withEnv */
            } /* End of stage */
        } /* End of timestamps */
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        save_environment(workspace, properties_file, stash_name)
        env_list = update_environment(stash_name, properties_file, env_list)
        withEnv(env_list)
        {
            currentBuild.description = "${env.BASELINE_NAME}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: false, useProjectRule: true])
        } /* withEnv */
    } /* finally */
}  /* node */
/* End Main Execution */
/*
 * Method definition
 */
def update_list(String element, List env_list) {
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=')[0]
    def element_value = element.tokenize('=')[1]

    for (env in env_list) {
        def env_key = env.tokenize('=')[0]
        def env_value = env.tokenize('=')[1]

        if (!found && element_key == env_key ) {
            found = true
            if (element_value != env_value) {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found) {
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name) {
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    stash includes: '*.properties', name: stash_name
} /* save_environment */

def update_environment(String stash_name, String properties_file, ArrayList env_list) {
    /*
        Merges the env_list with the contents of the unstashed properties file
    */

    // is there a way to get the unstashed files in a String/List?
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []
    for (element in env_list) {
        def element_key = element.tokenize('=')[0]
        def element_value = element.tokenize('=')[1]

        for (property in properties) {
            def property_key = property.tokenize('=')[0]
            def property_value = property.tokenize('=')[1]

            // Check for null
            property_value = property_value ?: ' '

            if (element_key == property_key && element_value != property_value) {
                echo "INFO: overwriting property ${property_key}"
                echo "'${element_value}' --> '${property_value}'"
                element_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${element_key}=${element_value}")
    } /* for env_list */

    for (property in properties) {
        def updated = false
        def property_key = property.tokenize('=')[0]
        def property_value = property.tokenize('=')[1]

        // Check for null
        property_value = property_value ?: ' '

        for (element in env_list) {
            def element_key = element.tokenize('=')[0]
            def element_value = element.tokenize('=')[1]

            // mark tag as alredy present
            updated = (element_key == property_key)
        } /* for env_list */

        if (!updated) {
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */

@NonCPS
def check_stage(String stage_name, ArrayList node_stages) {
    echo("Checking if ${stage_name} - ${params.RELEASE_ID} is allowed in ${node_stages}")
    return node_stages.contains(params.RELEASE_ID)
} /* check_stage */
